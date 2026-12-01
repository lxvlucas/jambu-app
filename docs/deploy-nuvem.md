# Deploy em nuvem (Render ou Fly.io)

A API roda em contêiner atrás do proxy HTTPS da plataforma, com PostgreSQL gerenciado.
Nenhum valor real aparece aqui: configure tudo no gerenciador de segredos da plataforma.

## Imagem

`Dockerfile` multi-stage: build com Maven (`-DskipTests`; os testes rodam antes, em
`scripts/verificar.ps1`) e runtime `eclipse-temurin:21-jre-alpine` com usuário não-root.
O `.dockerignore` é uma lista de permissão (só `pom.xml` e `src/main`): `.env*`, `.local/`,
`target/` e dumps nunca entram no contexto de build.

A imagem já define `SPRING_PROFILES_ACTIVE=prod`, `JAMBU_BIND_ADDRESS=0.0.0.0` e
`JAVA_TOOL_OPTIONS` com heap em 60% da memória do contêiner (cabe em 512 MB).

## Variáveis

| Variável | Produção |
| --- | --- |
| `PORT` | Informada pela plataforma (Render: automática; Fly.io: `internal_port` do `fly.toml`) |
| `JAMBU_DB_URL`, `JAMBU_DB_USER`, `JAMBU_DB_PASSWORD` | **Obrigatórias** |
| `JAMBU_DB_POOL_MAXIMO` | Opcional; conexões no pool (padrão 3) |
| `JAMBU_DB_POOL_MINIMO_OCIOSO` | Opcional; conexões ociosas mantidas (padrão 0, para o banco poder hibernar) |
| `JAMBU_DB_POOL_OCIOSO` | Opcional; ms até soltar uma conexão ociosa (padrão `60000` = 1 min) |
| `JAMBU_DB_POOL_VIDA_MAXIMA` | Opcional; vida máxima da conexão em ms (padrão `240000` = 4 min, abaixo do corte por ociosidade do provedor) |
| `JAMBU_DB_POOL_KEEPALIVE` | Opcional; teste periódico da conexão em ms (padrão `120000` = 2 min; menor que a vida máxima) |
| `JAMBU_DB_POOL_TIMEOUT_CONEXAO` | Opcional; espera por conexão em ms (padrão `45000` = 45 s, cobre o banco acordando) |
| `JAMBU_AUTH_CHAVE_REPETICAO` | **Obrigatória**; 32 bytes em Base64, igual em todas as instâncias |
| `JAMBU_AUTH_ORIGEM_WEB` | **Obrigatória**; origem HTTPS exata do app web |
| `JAMBU_AUTH_COOKIE_SEGURO` | Precisa ser `true` (padrão) |
| `JAMBU_FORWARD_HEADERS` | `native` (padrão do perfil `prod`); `none` é recusado em produção |
| `JAMBU_CORS_ORIGENS` | Opcional; outras origens de navegador além da web |
| `JAMBU_LIMITE_LOGIN_CONTA` | Opcional; padrão 10 por 15 minutos |
| `JAMBU_URL_COMPARTILHAMENTO` | Defina com a URL pública (o padrão aponta para localhost) |
| `JAMBU_FOTOS_STORAGE_TIPO` e `JAMBU_FOTOS_SUPABASE_*` | O disco do contêiner é efêmero: use `supabase` |

No perfil `prod`, a `VerificacaoProducao` recusa o boot, antes de abrir o banco, se
faltar uma variável obrigatória ou se cookie seguro/proxy confiável estiverem desligados.
A mensagem cita só os nomes das variáveis.

## Pool de conexões (banco que hiberna)

O perfil `prod` configura o Hikari para um PostgreSQL gerenciado que corta conexões ociosas e
suspende o banco sem tráfego (ex.: Neon, ~5 min). Com `minimum-idle=0`, o pool esvazia depois
de `idle-timeout` e o banco pode dormir; o primeiro acesso seguinte espera até
`connection-timeout` enquanto ele acorda. Se o provedor cortar antes de 5 min, reduza
`JAMBU_DB_POOL_VIDA_MAXIMA` (e o keepalive junto, que precisa ser menor).

Os tempos do pool são **números em milissegundos**: o Hikari recebe `long` e não entende unidade.
`45s` ou `4m` derrubam o boot com `Failed to bind properties under 'spring.datasource.hikari...'`.

## IP do cliente atrás do proxy

O limite de login por IP precisa do IP real do cliente. Com `JAMBU_FORWARD_HEADERS=native`,
o `RemoteIpValve` do Tomcat lê o `X-Forwarded-For` **somente** quando a conexão vem de um
proxy interno (`server.tomcat.remoteip.internal-proxies`; padrão: faixas privadas
`10/8`, `172.16/12`, `192.168/16`, `100.64/10`, `fc00::/7`, loopback) e usa o endereço mais
à direita que não é proxy, então o cliente não consegue forjar o próprio IP.

- Com `none` (padrão local), o cabeçalho é ignorado. Atrás de proxy, todos os clientes
  dividiriam o IP do proxy e um único atacante bloquearia o login de todos.
- `framework` é recusado no boot: o `ForwardedHeaderFilter` confia em cabeçalhos de qualquer
  origem.
- Se a plataforma conectar a partir de um endereço público, ajuste
  `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES` para a faixa documentada pela plataforma. Confira
  em staging, com o log de acesso, que o IP registrado é o do cliente e não o do proxy.

## CORS e app web

- O app nativo (Expo Android/iOS) não usa CORS: não é navegador.
- A allowlist é `JAMBU_CORS_ORIGENS` mais `JAMBU_AUTH_ORIGEM_WEB`, com credenciais. As origens
  são exatas: curinga, caminho, `http` público ou `null` derrubam o boot.
- Métodos: `GET, POST, PUT, DELETE`. Cabeçalhos: `Authorization`, `Content-Type`,
  `Idempotency-Key`, `X-XSRF-TOKEN`. `Retry-After` é exposto. O preflight `OPTIONS` responde
  sem autenticação.
- Os cookies (refresh web e CSRF) são `SameSite=Strict`. Por isso, web e API precisam estar no
  **mesmo site**, por exemplo `app.jambu.com` e `api.jambu.com`. Em domínios de sites
  diferentes (ex.: `*.vercel.app` e `*.onrender.com`) o navegador não envia o cookie e o login
  web não funciona.

## Riscos conhecidos

- **Bloqueio de login por terceiros.** O limite por conta (`jambu.limite-login-conta`,
  padrão 10 tentativas a cada 15 minutos, `JAMBU_LIMITE_LOGIN_CONTA`) conta **todas** as
  tentativas, inclusive as bem-sucedidas, vindas de qualquer IP. Quem souber o e-mail ou o
  username de alguém pode travar o login dessa pessoa por até 15 minutos. Mitigações futuras:
  contar só as falhas ou combinar a chave da conta com o limite por IP.
- **IP do cliente atrás do proxy não verificado.** Antes de abrir ao público, confira em
  staging, com o log de acesso, que o IP registrado é o do cliente e não o do proxy. Faça
  o teste de duas redes diferentes (Wi-Fi e dados móveis): os IPs registrados devem ser
  diferentes entre si e diferentes do endereço do proxy. Se aparecer sempre o mesmo IP, a
  plataforma conecta a partir de uma faixa fora de `server.tomcat.remoteip.internal-proxies`;
  defina `SERVER_TOMCAT_REMOTEIP_INTERNAL_PROXIES` (expressão regular de IPs) com a faixa
  documentada pela plataforma e repita o teste. Sem isso, todos os clientes dividem o IP do
  proxy e o limite por IP vira um bloqueio coletivo.

## Saúde

`GET /actuator/health` é público e não mostra detalhes. Render: configure como *Health Check
Path*. Fly.io: `[[http_service.checks]]` com `path = "/actuator/health"`. O `HEALTHCHECK` da
imagem cobre execuções com Docker.
