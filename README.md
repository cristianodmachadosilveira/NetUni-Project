# NetUni

Conectando habilidades, oportunidades e estudantes.

Projeto da A3 de Ciência da Computação (UNA, 2026), para as matérias de Algoritmos e Programação e
Projeto e Engenharia de Software. É um app para estudantes da UNA oferecerem e contratarem serviços
entre si (aulas de reforço, design, planilhas, formatação de trabalho, etc.).

Importante: o app **não processa pagamento**. O valor e a forma de pagamento (Pix, dinheiro...) são
combinados no chat e só ficam registrados. O pagamento acontece fora do NetUni.

## O que tem no repositório

- `backend/`: API em Java (Spring Boot + JPA + banco H2)
- `mobile/`: app em Flutter (ainda em teste, ver `mobile/README.md`)
- `web/`: versão web (uma página só, `web/index.html`) com apresentação da ideia e acesso à mesma API. O app mobile continua sendo o app principal
- `docs/`: rotas da API, rastreabilidade do RF09, onde ficam if/else e for no código, e os testes
- `prototipo-desktop/`: app desktop em Java Swing com a mesma cara e as mesmas funções da versão web no celular (fica no final deste arquivo)

## Requisitos funcionais

| RF | O que faz | Onde está no backend |
|---|---|---|
| RF01 | Cadastro | `UsuarioService.cadastrar` |
| RF02 | Login | `UsuarioService.login` |
| RF03 | Perfil e habilidades | `UsuarioService.atualizarPerfil` |
| RF04 | Publicar serviço (pedido ou oferta) | `ServicoService.criar` |
| RF05 | Editar e encerrar serviço | `ServicoService.atualizar` e `encerrar` |
| RF06 | Buscar serviços | `ServicoService.buscar` |
| RF07 | Ver detalhes do serviço | `ServicoService.visualizar` |
| RF08 | Chat da contratação | `ContratacaoService.enviarMensagem` |
| RF09 | Solicitar serviço | `ContratacaoService.solicitar` |
| RF10 | Acompanhar a contratação | `ContratacaoService.negociar` e `alterarStatus` |
| RF11 | Avaliar | `AvaliacaoService.avaliar` |
| RF12 | Portfólio | `PortfolioService` |
| RF13 | Comunidades como etiqueta do anúncio e filtro | `ComunidadeService` e `ServicoService.buscar` |

## Como rodar o backend

Precisa de JDK 17 ou mais novo e Maven.

```bash
cd backend
mvn test              # roda os testes
mvn spring-boot:run   # sobe a API em http://localhost:8080
```

O banco (H2) é criado sozinho na pasta `backend/data`. Na primeira vez entram alguns dados de
exemplo. A senha de todos é `123456`:

- ana@una.br
- bruno@una.br
- carla@una.br

Para testar o login:

```bash
curl -X POST localhost:8080/login -H "Content-Type: application/json" \
     -d '{"email":"bruno@una.br","senha":"123456"}'
```

As rotas estão em `docs/API.md`. Também dá para ver o banco em http://localhost:8080/h2-console (URL `jdbc:h2:file:./data/netuni`,
usuário `sa`, senha em branco).

Se quiser usar PostgreSQL em vez do H2: `mvn spring-boot:run -Dspring-boot.run.profiles=postgres`
(configure `DB_URL`, `DB_USER` e `DB_PASS`).

## Fluxo da demonstração

1. Cadastrar e fazer login
2. Preencher o perfil e as habilidades
3. Publicar um serviço
4. Com outra conta, buscar e abrir o serviço
5. Solicitar o serviço
6. Conversar e combinar valor e forma de pagamento
7. O prestador aceita e inicia
8. O contratante confirma a conclusão
9. O contratante avalia
10. O serviço aparece no portfólio do prestador

## Versão web

Abra `web/index.html` no navegador (é um arquivo só, o logo já vem dentro dele) (ou rode `python3 -m http.server -d web 5500` e acesse `http://localhost:5500`).
Ela usa a API publicada no Render. Para usar o backend local, abra `index.html?api=http://localhost:8080`.
Login de teste: `ana@una.br` / `123456`.

Telas da versão web: **Anúncios** (lista geral com busca e filtro por tipo), **Comunidades** (cada anúncio pode ter
a etiqueta de uma comunidade; a aba mostra só os anúncios dela, e eles continuam na lista geral), **Chat** (as conversas
das contratações, atualizando a cada 4 segundos) e **Perfil**.

## Publicar a API na internet (opcional)

Tem um `Dockerfile` em `backend/` e um `render.yaml` na raiz para publicar no Render (plano gratuito):
New, Blueprint, escolher este repositório. No plano gratuito a API dorme depois de um tempo sem uso
(a primeira chamada demora ~1 minuto) e o banco H2 é apagado quando ela reinicia.

## O que ainda falta

- Testar o app Flutter no emulador de ponta a ponta
- Notificações (o sino do app ainda não faz nada)
- Login com JWT (hoje é um token simples guardado no banco)
- Chat em tempo real (hoje precisa atualizar a tela)

---

# App desktop (Java Swing)

O `prototipo-desktop/NetUniApp.java` é a versão desktop do NetUni. Ele reproduz a **versão web no celular**
(`web/index.html`): mesmo tema "planeta Netuno", mesma barra de navegação embaixo (Anúncios, Comunidades,
Chat, Perfil) e as mesmas telas. Não usa dados falsos: conversa com a **mesma API REST** da web e do app Flutter.

## Como rodar

Precisa do JDK 21 ou mais novo e nenhuma biblioteca extra (um arquivo só):

```bash
cd prototipo-desktop
java NetUniApp.java                                # usa a API publicada (https://netuni-api.onrender.com)
java NetUniApp.java --api=http://localhost:8080    # usa o backend local
```

Para testar, entre com `ana@una.br` / `123456` (ou clique em "usar ana@una.br / 123456" na tela de login).
O servidor gratuito do Render pode levar até 1 minuto para acordar; o app avisa enquanto isso.
O endereço da API também pode ser trocado na tela de login ("trocar"). A API e o login ficam salvos
(java.util.prefs), como o `localStorage` da web.

## Telas e requisitos

| Tela | O que faz | RF |
|---|---|---|
| Início, Entrar, Criar conta | Landing com o planeta animado, login e cadastro | RF01, RF02 |
| Anúncios | Abas Todos/Pedidos/Ofertas, busca, detalhe, solicitar, encerrar e publicar (valor, a combinar ou troca) | RF04, RF05, RF06, RF07 |
| Comunidades | Lista, busca, criação (ícone e cor) e anúncios de cada comunidade | RF13 |
| Chat | Conversas com prévia da última mensagem; mensagens atualizadas a cada 4 segundos | RF08 |
| Contratações | Aceitar, registrar valor/pagamento, iniciar, concluir, cancelar e avaliar (1 a 5) | RF09, RF10, RF11 |
| Perfil | Dados do aluno, números, anúncios, portfólio e avaliações; perfil de outros alunos | RF03, RF11, RF12 |

## Tecnologias

* Java 21+ com Swing/Java2D: componentes desenhados à mão (cartões, botões em pílula, ícones da web em vetor).
* `java.net.http.HttpClient` para a API e um leitor de JSON próprio, sem dependências.
* O logo é lido de `web/logo.png`; se não achar o arquivo, o app desenha um planeta no lugar.
