# Bloco 1: Segurança (Issue #1)

> Registro de aprendizado do ArenaStock. Cada passo documenta o problema,
> a causa, a correção e como foi testado, para que a história do projeto
> possa ser lida (e entendida) por qualquer pessoa, inclusive eu no futuro.

## Como estou trabalhando

- **Branch:** `feature/seguranca`. A `main` fica sempre funcionando; cada melhoria
  nasce em uma branch e só entra na `main` quando está pronta.
- **Issue #1:** registra o *problema* e o plano antes do código. É o "porquê"
  por trás dos commits.
- **Commits pequenos:** um commit resolve um problema só, e a mensagem explica
  o que mudou e por quê.
- **`Refs #1` x `Closes #1`:** `Refs` só cria um link entre o commit e a Issue.
  `Closes` fecha a Issue quando o código chega à `main`, então só é usado no final.

---

## Passo 1: Ocultar a senha nas respostas da API

### 1.1 O problema (o "antes")

**Como reproduzi:**

1. Subi o projeto (`mvnw spring-boot:run`) com o MySQL ligado.
2. Cadastrei um usuário em `/cadastro-usuario` com a senha de teste `teste123`.
3. Fiz login em `/login`.
4. Cadastrei um produto na tela de Produtos.
5. Com o login ativo, abri no navegador `http://localhost:8080/api/produtos`.

**O que vi:** o JSON devolvido pela API trazia, dentro do campo `"usuario"`
de cada produto, o campo `"senha"` com o valor `teste123` completamente legível:

```json
"usuario": {
    "nome": "...",
    "login": "...",
    "senha": "teste123"
}
```

**Por que é grave:** qualquer pessoa logada, de qualquer cargo, que abrisse essa
URL veria a senha de quem cadastrou cada produto. Como muita gente reutiliza
senhas, o vazamento ultrapassa o sistema.

### 1.2 A causa

O vazamento é uma cadeia de três fatos:

1. **`Produto` tem um `Usuario` dentro dele** (o responsável pelo cadastro),
   carregado de forma `EAGER`, ou seja, sempre junto com o produto.
2. **`Usuario` tem o campo `senha`**, e a entidade não dizia nada sobre escondê-lo.
3. **O Spring converte objetos Java em JSON usando a biblioteca Jackson**, e o
   comportamento padrão do Jackson é incluir **todos** os campos do objeto.

Resultado: ao devolver um `Produto`, o Jackson percorre o objeto inteiro, entra
no `Usuario` e escreve a `senha` no JSON.

O mesmo acontece em qualquer endpoint que devolva um objeto que contenha um
`Usuario` (movimentações, auditoria etc.), não só em `/api/produtos`.

### 1.3 A correção

Arquivo: `model/Usuario.java`

```java
import com.fasterxml.jackson.annotation.JsonProperty;

    @NotBlank(message = "A senha é obrigatória.")
    // WRITE_ONLY: o Jackson aceita este campo ao LER um JSON de entrada,
    // mas nunca o inclui ao ESCREVER um JSON de saída.
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    @Column(nullable = false, length = 100)
    private String senha;
```

**O que cada parte faz:**

| Peça | Função |
|---|---|
| Jackson | Biblioteca que converte objetos Java em JSON e o contrário |
| `@JsonProperty` | Anotação que controla como um campo aparece no JSON |
| `Access.WRITE_ONLY` | O campo só *entra* (JSON de entrada) e nunca *sai* (JSON de saída) |

**Por que na entidade e não no controller:** a regra fica junto do dado
sensível. Assim ela vale para todos os endpoints atuais e futuros, sem depender
de lembrar de proteger cada um.

### 1.4 Como testei (o "depois")

- [x] Reiniciei o servidor e abri `/api/produtos` de novo: o campo `"senha"` não aparece mais.
- [x] Fiz logout e login novamente: continua funcionando (o login usa formulário HTML, que não passa pelo Jackson).
- [x] Cadastrei um produto novo pela tela: continua funcionando.

### 1.5 Limites desta correção

Isto esconde a senha na **saída** da API, mas **não protege a senha em si**:

- No banco, a coluna `senha` continua com o texto puro (`SELECT login, senha FROM usuarios;` mostra `teste123`).
- Quem tiver acesso ao banco ou a um backup vê todas as senhas.

Isso é resolvido no **Passo 2** (hash com BCrypt). São dois commits separados
porque são dois problemas diferentes, com duas causas e duas correções.

### 1.6 O que aprendi

- Objetos que saem da API devem ser pensados como uma "vitrine": nem tudo que
  existe na entidade deve aparecer nela.
- Entidades JPA usadas direto como resposta HTTP são arriscadas, porque qualquer
  campo novo passa a vazar automaticamente. A solução mais robusta (a longo
  prazo) é usar DTOs, objetos próprios para a resposta.
- Reproduzir o problema antes de corrigir prova que a falha existe e prova que
  a correção funcionou.

---

## Passo 2: Senhas com hash BCrypt

### 2.1 O problema (o "antes")

Rodei no banco:

```sql
SELECT login, senha FROM usuarios;
```

**O que vi:** a senha de cada usuário gravada exatamente como foi digitada
No meu teste, a senha de teste apareceu como `78901`, legível para qualquer
pessoa com acesso ao banco.

**Por que é grave:** quem conseguir ler o banco (backup vazado, invasão,
acesso indevido) sabe a senha de todos. Como muita gente reutiliza senhas,
o dano ultrapassa o sistema. O Passo 1 escondeu a senha na API, mas não
protegeu o dado em si.

### 2.2 O conceito

- **Hash:** função de mão única. Transforma `teste123` em uma sequência como
  `$2a$10$...`. Não existe caminho de volta.
- **Como o login funciona então:** aplica-se o mesmo algoritmo à senha digitada
  e **compara-se hash com hash**.
- **BCrypt** foi feito para senhas por dois motivos:
  - é **lento de propósito**, o que encarece ataques de tentativa e erro;
  - usa **salt** (valor aleatório embutido no hash), então a mesma senha gera
    hashes diferentes para pessoas diferentes.

### 2.3 O que mudei

| Arquivo | Mudança |
|---|---|
| `pom.xml` | Dependência `spring-security-crypto` (só as ferramentas de criptografia; o Spring Security completo vem no Passo 4) |
| `config/PasswordConfig.java` | Novo. Declara um `@Bean` do tipo `PasswordEncoder` (BCrypt) |
| `service/UsuarioService.java` | `cadastrar()` usa `encode()`; `autenticar()` usa `matches()` |

**Conceitos usados:**

- **`@Configuration` + `@Bean`:** ensinam o Spring a criar um objeto uma única
  vez e entregá-lo onde for pedido.
- **Injeção de dependência:** o `UsuarioService` recebe o `PasswordEncoder` pelo
  construtor, sem `new` espalhado pelo código. Trocar o algoritmo no futuro
  exige mudar um lugar só.

### 2.4 Erros que apareceram (e o que ensinaram)

- **`package org.springframework.context.security.crypto.bcrypt does not exist`**
  O `import` tinha a palavra `context` a mais. O Java compara o caminho do
  pacote letra por letra. A mensagem do Maven já aponta arquivo, linha e coluna
  (`PasswordConfig.java:[6,58]`).
- **`git add` com caminho errado** (`pathspec ... did not match any files`)
  Eu estava na subpasta `spring`, e o Git interpreta caminhos a partir da pasta
  atual. Regra: antes de cada `git add`, olhar o prompt e usar o caminho que o
  próprio `git status` mostra.
- **`git add .` é arriscado** num repositório público: pode levar senhas e
  arquivos locais. Adicionar arquivo por arquivo e conferir com `git status`.

### 2.5 Como testei (o "depois")

- [ ] Recriei o banco (`DROP DATABASE` / `CREATE DATABASE`) e o Hibernate
      recriou as tabelas sozinho (`ddl-auto=update`).
- [ ] Cadastrei um usuário e fiz login: funcionou.
- [ ] `SELECT login, senha FROM usuarios;` mostrou `$2a$10$...` com 60 caracteres.
- [ ] Dois usuários com a mesma senha geraram hashes diferentes (salt).
- [ ] Login com senha errada falhou.

### 2.6 Limites e próximos passos

- Usuários antigos (com senha em texto puro) deixam de conseguir entrar. Em um
  sistema com dados reais seria preciso uma migração gradual: aceitar a senha
  antiga uma vez, gerar o hash e regravar.
- Ainda falta controlar **quem pode escolher o cargo** (Passo 3) e **exigir
  login nas rotas** (Passo 4).

### 2.7 O que aprendi

- Nunca se guarda a senha original, só o hash.
- Salt faz a mesma senha gerar hashes diferentes.
- Ler a mensagem de erro completa (arquivo, linha, coluna) resolve a maioria
  dos problemas sem tentativa e erro.

---

## Passo 3: O cargo não pode ser escolhido no cadastro público

### 3.1 O problema (o "antes")

A tela `/cadastro-usuario` tinha um campo **Cargo** com as opções
Administrador, Gerente e Estoquista, e o valor escolhido pelo visitante era
gravado no banco.

**Como reproduzi:** cadastrei o usuário `invasor` escolhendo Administrador,
fiz login e consegui acessar a Auditoria.

**Como o problema se manifestava:** o formulário oferecia o campo Cargo com a
opção Administrador, e o valor escolhido era gravado no banco. Um usuário que
cadastrei antes da correção, escolhendo esse cargo, ficou como ADMINISTRADOR.
O commit `define o cargo no servidor e remove a escolha de cargo do cadastro` remove o campo da tela.

> Não salvei uma captura no momento do teste. O resultado da seção 3.4 foi
> capturado depois da correção e inclui, na mesma tabela, o usuário criado antes.

**Por que é grave:** qualquer visitante vira administrador em três cliques.
O sistema confia no cargo gravado no banco, então um cargo falso passa por
verdadeiro. Nenhuma permissão futura faria sentido com isso aberto.

### 3.2 A causa e a lição principal

O cargo vinha do formulário, ou seja, **de quem estava fazendo o pedido**.

> **Nunca confie nos dados que vêm do cliente.** O navegador é território do
> usuário; o servidor é o único lugar onde as regras de segurança valem.

Esconder o campo na tela não resolve sozinho. O formulário é só uma
conveniência: quem conhece HTTP monta o pedido à mão, incluindo um
`cargo=ADMINISTRADOR` que o formulário nem tem. A proteção precisa estar no
servidor.

### 3.3 A correção (duas partes)

1. **Tela:** removi o bloco do campo Cargo em `cadastro-usuario.html`.
2. **Servidor:** em `UsuarioService.cadastrar()`, o cargo é definido pelo
   próprio sistema e **sobrescreve** qualquer valor recebido:
   - se `usuarioRepository.count() == 0` (primeiro usuário), vira `ADMINISTRADOR`;
   - caso contrário, vira `ESTOQUISTA` (o cargo de menor poder).

A regra fica no **service** (regra de negócio) e não no controller, para valer
por qualquer caminho que chame `cadastrar()`. Princípio aplicado: **menor
privilégio**, ou seja, todo mundo começa com o mínimo e só ganha poder por
decisão de quem já o tem.

### 3.4 Como testei (o "depois")

- [x] A tela de cadastro não mostra mais o campo Cargo.
- [x] Cadastrei um usuário comum: `SELECT login, cargo FROM usuarios;` mostrou `ESTOQUISTA`.
- [x] Esse usuário não viu o menu Auditoria.
- [x] **O ataque:** simulei quem ignora a tela, enviando o pedido direto:

```
curl.exe -X POST http://localhost:8080/cadastro-usuario -d "nome=Hacker&email=h@h.com&login=hacker&senha=12345678&cargo=ADMINISTRADOR"

**Resultado no banco** (`SELECT login, cargo FROM usuarios;`):

```
login        cargo
----------   -------------
admin_antigo   ADMINISTRADOR   <- cadastrado ANTES da correção, escolhendo o cargo
usuario_novo    ESTOQUISTA      <- cadastrado DEPOIS, pelo formulário
hacker       ESTOQUISTA      <- enviado via curl pedindo ADMINISTRADOR
```

A mesma consulta mostra os dois momentos: o cargo escolhido livremente antes da
correção e o cargo definido pelo servidor depois, inclusive quando o pedido
tentou forçar ADMINISTRADOR.
```

O usuário `hacker` apareceu no banco como `ESTOQUISTA`, mesmo pedindo
`ADMINISTRADOR`. Esse teste prova que a proteção está no servidor e não na tela.
O `curl` não imprime nada porque o servidor responde com um redirecionamento
sem corpo; a prova está no banco.

### 3.5 Limites da solução (honestidade técnica)

- **"O primeiro usuário vira administrador" serve para desenvolvimento.** Num
  sistema publicado, o primeiro visitante poderia tomar o controle. No deploy,
  isso será trocado por um administrador criado de forma controlada (por
  exemplo, por variável de ambiente).
- **Usuários antigos não mudam.** Quem já estava no banco mantém o cargo
  antigo e precisa ser corrigido manualmente:
  `UPDATE usuarios SET cargo = 'ESTOQUISTA' WHERE login = '...';`
- **Não existe tela para promover usuários.** Por enquanto a promoção é feita
  direto no banco. Uma tela de gestão de usuários (só para administradores) é
  uma melhoria futura.
- **O campo `cargo` ainda é um texto livre** (`String`). Um `enum` (`Cargo`)
  impediria valores inválidos e erros de digitação.

### 3.6 Lição sobre o Git neste passo

O commit não subiu na primeira tentativa. Sequência de sinais que mostra isso:
`pathspec ... did not match any files` + `Changes not staged for commit` +
`Everything up-to-date`. A causa foi rodar o `git add` dentro da subpasta
`spring`, e o Git lê os caminhos a partir da pasta atual. Regra: **um terminal
para o servidor (pasta `spring`) e outro para o Git (raiz do repositório).**

Também notei que o VS Code reformatou o `UsuarioService.java` inteiro ao salvar
(`){` virou `) {`), misturando estilo com lógica no mesmo diff. Vale ler o
`git diff` antes de cada commit e, se necessário, desligar o *Format On Save*.

### 3.7 O que aprendi

- Segurança de verdade acontece no servidor; a tela é só interface.
- Princípio do menor privilégio: o padrão deve ser o mínimo de poder.
- Provar a correção atacando o sistema do mesmo jeito que um invasor atacaria
  (o teste do `curl`) vale mais que só olhar a tela.
- Conhecer e registrar os limites da própria solução faz parte do trabalho.


---

## Passo 4: Proteger as rotas da API

### 4.1 O problema (o "antes")

A proteção dependia de cada método dos controllers lembrar de checar o login
(16 verificações manuais espalhadas). Testei a API **sem estar logado**, com o
servidor rodando:

```
curl.exe -s -o NUL -w "%{http_code}\n" <url>
```

| Rota | Resposta sem login | Leitura |
|---|---|---|
| `/api/produtos` | 401 | protegida |
| `/api/produtos/buscar?nome=a` | 200 | **aberta** |
| `/api/produtos/1` | 200 | **aberta** |
| `/api/categorias` | 200 | **aberta** |
| `/api/movimentacao` | 500 | **aberta** (ver 4.3) |
| `/api/movimentacao/produto/1` | 500 | **aberta** (ver 4.3) |
| `/api/auditoria` | 401 | protegida |

**Como ler:** `200` = qualquer pessoa lê os dados; `401` = o controller recusou
por falta de login. (Nas páginas HTML, a recusa aparece como `302`, um
redirecionamento ao login; a API responde 401 diretamente.)

**Teste visual:** numa janela anônima (sem login), abri
`/api/produtos/buscar?nome=<parte do nome de um produto>`. A resposta trouxe o
produto e, dentro dele, o objeto `usuario` com id, nome, login, e-mail, cargo e
data de criação. O campo `senha` não apareceu, pois o Passo 1 o esconde.

**Por que é grave:** quem nunca se cadastrou lê dados do estoque e, junto, dados
dos usuários que cadastraram cada produto (além da senha, que o Passo 1
escondeu).

### 4.2 A causa

A regra era "aberto, a menos que o método cheque a sessão". Bastou esquecer a
checagem em alguns métodos para a rota ficar aberta, e esquecer não gera erro
nenhum. A segurança dependia da memória de quem escreve o código.

A direção correta é inverter a regra: **negar por padrão**. Tudo fica fechado e
só se libera o que é público de propósito (login, cadastro, arquivos estáticos).
Assim, esquecer de liberar uma rota a deixa fechada, e não aberta.

### 4.3 Descobertas paralelas

**Bug independente ([Issue #2](https://github.com/Lucas937-hub/ArenaStock/issues/2)).** `GET /api/movimentacao` respondia `200` com a lista vazia, mas com dados passou a responder `500`:

```
No serializer found for class ...ByteBuddyInterceptor
(through reference chain: Movimentacao["produto"]
 -> Produto$HibernateProxy["usuario"]
 -> Usuario$HibernateProxy["hibernateLazyInitializer"])
```

`Movimentacao.produto` e `.usuario` são `LAZY`: o Hibernate entrega um *proxy*
(um "vale-retirada" no lugar do objeto) e o Jackson não sabe serializá-lo.
`500` **não** significa protegida: a rota executou a consulta sem pedir login e
só quebrou ao montar o JSON. Uma rota protegida responderia `401` antes de
consultar. A correção (DTOs em vez de entidades) fica para a Issue #2, para não
misturar assuntos neste passo.

**Divulgação de informação.** A página de erro mostrou a um visitante anônimo
nomes de classes, bibliotecas, versões e a pilha de chamadas. Vem do DevTools,
que exibe erros completos em desenvolvimento. A revisar no bloco de deploy.

### 4.4 Anotação sobre o ambiente

O banco local é **MariaDB 10.4.32** (`SELECT VERSION();`), provavelmente do
XAMPP, enquanto o README diz MySQL. O Hibernate avisa que a versão `5.5.5`
informada pelo MariaDB não é suportada pelo dialeto MySQL. Funciona, mas é um
ponto a decidir no bloco de deploy.

### 4.5 O que aprendi até aqui

- `400`, `401`, `404`, `500`: o código HTTP diz em que etapa o pedido parou.
  `400` = pedido malformado (nem chegou ao código); `401` = falta de login;
  `500` = o código rodou e quebrou.
- Entidades expostas direto na API causam vazamento (Passo 1) e quebras (este
  passo). O caminho profissional são DTOs.
- Um achado fora do escopo vira uma Issue própria, e não um remendo no meio
  de outro passo.

### 4.6 Etapa 4.1: adicionar o Spring Security sem mudar o comportamento

- Troquei `spring-security-crypto` por `spring-boot-starter-security`.
- Criei `SecurityConfig` com `permitAll` e CSRF desligado de forma temporária.
- Motivo da etapa: separar a mudança de infraestrutura da mudança de regras.
  Se algo quebrasse, a causa seria a biblioteca e não as regras.
- Sozinho, o Spring Security tranca tudo e liga o CSRF. Por isso foi preciso
  uma configuração própria que o neutraliza.
- Prova de que a biblioteca está ativa: cabeçalhos `X-Frame-Options` e
  `X-Content-Type-Options` na resposta do `/login`.
- Dívida registrada: `csrf.disable()` precisa ser religado na etapa 4.4.

### 4.7 Etapa 4.2: o login passa a ser feito pelo Spring Security

**O que mudou**
- `CustomUserDetailsService`: ensina o Spring a buscar o usuário no nosso banco
  (login, hash BCrypt e papel, que vem do cargo).
- `SecurityConfig`: `formLogin` com a nossa tela, `POST /login` processado pelo
  Spring e campos `login` e `senha`.
- `successHandler`: grava `usuarioLogado` na sessão após o login.
- Removi o `POST /login` do `UsuarioController`: o filtro intercepta o pedido
  antes do controller, então o método ficaria como código morto.

**Conceitos**
- O pedido atravessa a fila de filtros antes de chegar aos controllers. O
  `POST /login` é tratado ali, e o controller nem chega a ser chamado.
- `UserDetailsService` = "como encontrar o usuário". O `PasswordEncoder`
  (BCrypt, do Passo 2) compara a senha digitada com o hash.
- O cargo vira *papel* (`ROLE_...`), que será usado nas permissões do Passo 5.
- **Ponte:** os 16 controllers ainda leem `usuarioLogado` da sessão, então o
  `successHandler` a preenche. Isso evita reescrever tudo de uma vez.

**Testes feitos**
- Login correto entra no dashboard.
- Login incorreto volta a `/login?erro` com a mensagem.
- Perfil e Produtos funcionam.
- Acessar `/dashboard` sem login volta para o login. (Nesta etapa quem barra é
  a checagem manual do controller, porque as rotas ainda estão liberadas.)

**Dívidas registradas**
- Rotas liberadas (`permitAll`): resolvido na 4.3.
- `csrf.disable()` e logout por GET: resolvidos na 4.4.
- `UsuarioService.autenticar()` ficou sem uso: remover ao fim do passo.

### 4.8 Etapa 4.3: negar por padrão

**O que mudou:** `anyRequest().permitAll()` virou `anyRequest().authenticated()`.
Ficam públicos só `/login`, `/cadastro-usuario`, `/error` e `/css/**`. Sem login,
`/api/**` responde 401 (via `HttpStatusEntryPoint`) e as páginas redirecionam
para `/login`.

**Resultado (mesmos comandos do "antes", sem login):**

| Rota | Antes | Depois |
|---|---|---|
| `/api/produtos` | 401 | 401 |
| `/api/produtos/buscar?nome=a` | 200 | **401** |
| `/api/produtos/1` | 200 | **401** |
| `/api/categorias` | 200 | **401** |
| `/api/movimentacao` | 500 | **401** |
| `/api/movimentacao/produto/1` | 500 | **401** |
| `/api/auditoria` | 401 | 401 |

**Conceitos:** a ordem das regras importa (primeira que combina vence), por isso
`anyRequest()` vem por último. A regra "negar por padrão" faz esquecer de liberar
uma rota deixá-la fechada, e não aberta.

**Observação:** sem o cabeçalho `Accept: text/html` (como o `curl`), uma página
protegida responde 401; com ele (como o navegador), redireciona para `/login`.

**Efeito colateral:** o erro 500 da Issue #2 deixou de ser visível a anônimos;
só usuários logados o veem.

### 4.9 Etapa 4.4: religar a proteção CSRF

**O problema que resolve:** o `csrf.disable()` das etapas 4.1 a 4.3 deixava
passar um ataque. Com o usuário logado no ArenaStock, um site malicioso pode
fazer o navegador dele enviar um `POST` ou `DELETE` para o sistema. O navegador
anexa o cookie de sessão sozinho, e o servidor acha que o pedido veio do usuário.

**Como a proteção funciona:** o servidor entrega a cada página um **token
secreto** e exige que todo pedido que altera dados (POST, PUT, PATCH, DELETE)
o devolva. O site malicioso não consegue ler o token (política de mesma origem
do navegador), então o pedido dele é recusado com `403`. Pedidos `GET` não são
verificados, e por isso um `GET` nunca deve alterar dados.

**O que mudou**
- `SecurityConfig`: removi o `csrf.disable()` (o CSRF vem ligado por padrão).
  Com ele ligado, o logout padrão do Spring só aceita POST, mas os links "Sair"
  são GET. Por isso mantive o logout por GET de forma **explícita e temporária**
  com `logoutRequestMatcher`, para esta etapa mudar uma coisa só.
- `categorias.html`, `produtos.html` e `movimentacoes.html`:
  - duas `<meta>` no `<head>` (`_csrf` e `_csrf_header`), preenchidas pelo
    Thymeleaf com o token e o nome do cabeçalho;
  - duas constantes no JavaScript (`csrfToken` e `csrfHeader`);
  - o cabeçalho enviado nos 4 `fetch` que alteram dados (criar e excluir
    categoria, excluir produto, registrar movimentação), usando
    `[csrfHeader]: csrfToken` (chave calculada: o nome do cabeçalho vem da
    variável).
- Os formulários com `th:action` (login, cadastro de usuário, cadastro de
  produto) **não precisaram de mudança**: o Thymeleaf insere o campo oculto com
  o token automaticamente.

**Prevendo o que quebra:** antes de religar, listei o que dependia do token:
formulários com `th:action` (automático), os 4 `fetch` (manual) e o link "Sair"
(GET). Planejar o impacto antes evitou descobrir os problemas um a um.

**Testes feitos**
- Logado, no Console da página de Categorias, um `POST` **sem** token:

```js
fetch("/api/categorias", {method: "POST", headers: {"Content-Type": "application/json"}, body: JSON.stringify({nome: "SemToken"})}).then(r => console.log(r.status))
```

  Resultado: **403**. É a resposta que um site malicioso receberia: tem o cookie
  de sessão, mas não tem o token.
- Pelas telas, que enviam o token, tudo funcionou: criar e excluir categoria,
  cadastrar e excluir produto, registrar movimentação, cadastrar usuário, sair
  e entrar de novo.
- Os sete `curl` da API sem login continuam respondendo `401`.

**Limite do teste:** o teste do Console prova que o servidor recusa pedidos sem
token, que é o mecanismo de defesa. Ele não simula um site externo de verdade.

**Dívidas registradas (etapa 4.5)**
- O logout ainda é por `GET`, e deve ser `POST` com token.
- O `GET /logout` do `UsuarioController` e o `UsuarioService.autenticar()` ficaram
  sem uso desde a etapa 4.2 e devem ser removidos.

### 4.10 Etapa 4.5: logout por POST e limpeza do código sem uso

**Por que:** um `GET` não deve alterar dados. Com logout por GET, uma página
maliciosa pode derrubar a sessão de quem está logado (por exemplo, com uma
imagem apontando para `/logout`). Passou a ser `POST` com token CSRF, como as
demais ações que alteram dados.

**O que mudou**
- `SecurityConfig`: `logoutUrl("/logout")` sem o `logoutRequestMatcher` por GET
  da etapa 4.4. Com o CSRF ligado, o Spring aceita só POST.
- Os 6 templates: o link `<a th:href="@{/logout}">` virou
  `<form th:action="@{/logout}" method="post">` com um `<button>`. O
  `th:action` insere o token automaticamente. O CSS recebeu regras para o botão
  ter a mesma aparência dos demais itens do menu.
- `UsuarioController`: removi o `GET /logout` antigo. Ele **precisava** sair:
  com o filtro aceitando só POST, esse método voltaria a ser alcançado e
  manteria o logout por GET, anulando a mudança.
- `UsuarioService`: removi `autenticar()`, sem uso desde a etapa 4.2 (a
  conferência de senha passou ao Spring Security).

**Testes feitos**
- "Sair" nas páginas testadas encerra a sessão e leva ao login.
- `GET /logout` pela barra de endereço não derruba a sessão.
- `POST /logout` sem token, pelo Console: 403.
- Login, cadastro e telas continuam funcionando.
- Os sete `curl` da API sem login seguem em 401.

**Aprendizado:** remover código antigo faz parte da mudança. Deixar o
`GET /logout` do controller teria mantido uma porta dos fundos aberta.

### 4.11 Fechamento do Passo 4

| Critério (Issue #1) | Estado |
|---|---|
| Rotas da API exigem login | Atendido: as 7 rotas respondem 401 sem login |
| Negar por padrão | Atendido (`anyRequest().authenticated()`) |
| Proteção CSRF | Atendida, inclusive no logout |
| Login via Spring Security | Atendido (`UserDetailsService` + BCrypt) |

**Pendências que continuam abertas**
- Permissões por cargo (Passo 5): hoje qualquer usuário logado pode tudo.
- Issue #2: `GET /api/movimentacao` retorna 500 quando há dados (proxy LAZY).
- Administrador inicial por variável de ambiente, no deploy.
- O ambiente é MariaDB 10.4 e o README diz MySQL.


## Passo 5: Permissões por cargo

### 5.1 O problema (o "antes")

Hoje qualquer usuário logado pode executar todas as ações, exceto abrir a
Auditoria, que tem uma checagem manual própria no controller. O README promete
perfis com permissões diferentes.

**Teste:** com o usuário `teste_estoque` (cargo `ESTOQUISTA`, confirmado por
`SELECT login, cargo FROM usuarios;`), executei pelas telas:

| Ação | Resultado hoje | Esperado (matriz proposta) |
|---|---|---|
| Criar categoria | funcionou
| Excluir categoria | funcionou
| Excluir produto | funcionou
| Abrir Auditoria | bloqueado (menu oculto e `/auditoria` redireciona)

**Leitura:** a única proteção por cargo existente é a da Auditoria. As demais
ações dependem só de o usuário estar logado.

> A coluna "Esperado" segue a matriz proposta e muda se a matriz mudar.