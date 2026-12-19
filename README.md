# fiapx-videos

[![Quality Gate](https://sonarcloud.io/api/project_badges/measure?project=fiap-postech-hacka-lf_fiapx-videos&metric=alert_status)](https://sonarcloud.io/project/overview?id=fiap-postech-hacka-lf_fiapx-videos)
[![Cobertura](https://sonarcloud.io/api/project_badges/measure?project=fiap-postech-hacka-lf_fiapx-videos&metric=coverage)](https://sonarcloud.io/project/overview?id=fiap-postech-hacka-lf_fiapx-videos)

Serviço **Vídeos** do **FIAP X** (Hackathon SOAT Fase 5): recebe os vídeos dos usuários, controla o status de cada um e entrega o pacote de frames pronto.

## Responsabilidade

O Vídeos é a **fonte da verdade do status** do vídeo (a máquina de estados completa está em [`estados-do-video.md`](https://github.com/fiap-postech-hacka-lf/fiapx-arquitetura/blob/main/docs/discovery/estados-do-video.md)). Ele:

- emite a URL pré-assinada de **upload** (PUT direto no S3) e a de **download** do zip de frames;
- guarda os vídeos e o histórico de status no PostgreSQL (RDS), sempre filtrando pelo dono (`sub` do token);
- publica `VideoProntoParaProcessar` e `VideoFalhou` pelo **outbox** (na mesma transação da mudança de status);
- consome o `ObjectCreated` do S3 (o upload terminou) e os resultados do Processador (`ProcessamentoIniciado`, `ProcessamentoConcluido`, `ProcessamentoFalhou`), de forma idempotente;
- **reconcilia** os prazos: upload não enviado, vídeo parado na fila ou em processamento, retenção de 7 dias.

Não faz: processar vídeo (é do Processador), enviar e-mail (é da Notificação) nem autenticar usuário (é do Cognito).

## Fluxo

```mermaid
sequenceDiagram
    actor U as Usuário
    participant V as Vídeos
    participant S3 as S3 (bucket)
    participant Q as SQS uploads
    participant T as SNS video-eventos
    participant P as Processador
    participant R as SQS resultados

    U->>V: POST /api/videos
    V-->>U: 201 + URL PUT assinada (15 min)
    U->>S3: PUT original.mp4
    S3->>Q: ObjectCreated
    Q->>V: consumidor de uploads
    V->>T: VideoProntoParaProcessar (outbox)
    T->>P: fila do Processador
    P->>R: Iniciado / Concluido / Falhou
    R->>V: consumidor de resultados
    V->>T: VideoFalhou (só na falha, outbox)
    U->>V: GET /api/videos/{id}/download
    V-->>U: 200 + URL GET assinada (15 min)
```

## API

Todas as rotas exigem o **access token** do Cognito. Só `/actuator/health/**` é público. O contrato oficial é o [`videos.openapi.yaml`](https://github.com/fiap-postech-hacka-lf/fiapx-arquitetura/blob/main/docs/contratos/videos.openapi.yaml); o Swagger local (`/swagger-ui.html`, só no perfil `local`) é gerado do código e deve bater com ele.

| Rota | O que faz | Respostas |
|---|---|---|
| `POST /api/videos` | Solicita o upload; devolve o `videoId`, a URL PUT e os `cabecalhos` que o cliente deve enviar | **201**; 400, 401, 409 (10 em andamento), 413 (> 500 MB), 429 |
| `GET /api/videos` | Lista os vídeos do usuário, paginada | **200**; 400, 401, 429 |
| `GET /api/videos/{id}` | Detalhe com o histórico de status | **200**; 401, 404, 429 |
| `GET /api/videos/{id}/download` | URL GET do zip de frames, válida por 15 min | **200**; 401, 404, 409 (ainda não concluído), 410 (passou de 7 dias), 429 |
| `POST /api/videos/{id}/reprocessar` | Reenfileira um vídeo que falhou | **202**; 401, 404, 409, 410, 429 |

- Erros em `application/problem+json`, com `codigo` estável e `correlationId`.
- Vídeo de outro usuário e id inexistente respondem o mesmo **404** (sem enumeração).
- `POST /api/videos/{id}/upload-concluido` existe no contrato como plano B, mas **não foi implementado**: a PoC de upload provou o caminho S3 → SQS.
- O upload assina `Content-Length`, `Content-Type` e `If-None-Match: *`: outro tamanho responde 403 e o reenvio pela mesma URL, 412 (provados na AWS no smoke da janela).

## Mensagens

Contratos em [`fiapx-arquitetura/docs/contratos`](https://github.com/fiap-postech-hacka-lf/fiapx-arquitetura/tree/main/docs/contratos), copiados para `src/test/resources/contratos/` por `scripts/sincronizar-contratos.sh`.

| Direção | Mensagem | Origem / destino |
|---|---|---|
| Publica | `VideoProntoParaProcessar` v1 | tópico `fiapx-video-eventos`, via outbox |
| Publica | `VideoFalhou` v1 (sem e-mail) | tópico `fiapx-video-eventos`, via outbox |
| Consome | `ObjectCreated` do S3 | fila `fiapx-videos-uploads` (+ DLQ, 3 recebimentos) |
| Consome | `ProcessamentoIniciado`, `ProcessamentoConcluido`, `ProcessamentoFalhou` v1 | fila `fiapx-videos-resultados` (+ DLQ, 5 recebimentos), assinada no `fiapx-processamento-eventos` com filtro por `type` |

- **Publicar:** dentro da transação do caso de uso, `outbox.registrar(...)`. O `OutboxPublisher` publica a cada 1 s (lotes de 50, `FOR UPDATE SKIP LOCKED`, seguro com 2 réplicas).
- **Consumir:** um `MensagemHandler` por tipo e versão. O `ProcessadorMensagemSql` garante a idempotência pelo `messageId` (tabela `mensagem_processada`) na mesma transação do handler. O consumidor de uploads (`UploadsS3Consumidor`) é separado, porque o evento do S3 não usa o nosso envelope.
- Resultado de uma `tentativa` antiga, de vídeo em estado final ou de chave que não é a do vídeo é ignorado e contado em `fiapx.videos.evento_ignorado` (a chave errada vai para a DLQ).

## Banco de dados

PostgreSQL 17 (RDS `db.t3.micro`, banco `videos`). O esquema é criado pelo Flyway na partida do serviço; **estes são os scripts de criação do banco**:

- [`V1__mensageria.sql`](src/main/resources/db/migration/V1__mensageria.sql): `outbox` e `mensagem_processada`;
- [`V2__videos.sql`](src/main/resources/db/migration/V2__videos.sql): `videos` (com `version` para o lock otimista) e `historico_status_video`.

O modelo e as decisões estão em [`modelo-de-dados.md`](https://github.com/fiap-postech-hacka-lf/fiapx-arquitetura/blob/main/docs/discovery/modelo-de-dados.md).

## Configuração

| Propriedade | Padrão | Variável no EKS |
|---|---|---|
| `fiapx.videos.bucket` | obrigatória | `VIDEOS_BUCKET` |
| `fiapx.videos.fila-uploads` | obrigatória com o consumidor ligado | `VIDEOS_FILA_UPLOADS` |
| `app.messaging.destinos.video-eventos` | | `MESSAGING_DESTINO_VIDEO_EVENTOS` (ARN do tópico) |
| `app.messaging.consumidor.filas` · `app.messaging.dlqs` | | `APP_MESSAGING_CONSUMIDOR_FILAS` · `APP_MESSAGING_DLQS` |
| `app.seguranca.issuer` · `app.seguranca.client-ids` | | `COGNITO_ISSUER` · `COGNITO_CLIENT_IDS` |
| `fiapx.videos.limite-em-andamento` | `10` | |
| `fiapx.videos.retencao` | `P7D` | |
| `fiapx.videos.validade-url` | `PT15M` | |
| `fiapx.videos.reprocessamento.validade-minima-original` | `PT3H` | |
| `fiapx.videos.reconciliacao.intervalo` | `PT5M` | |
| `fiapx.videos.reconciliacao.prazo-upload` · `prazo-fila` · `prazo-processamento` | `PT1H` · `PT2H` · `PT1H` | `FIAPX_VIDEOS_RECONCILIACAO_PRAZO_*` (só para demonstração) |
| `fiapx.videos.reconciliacao.lote` | `100` | |
| `fiapx.videos.limpeza.retencao-mensageria` | `P14D` | |

O tamanho máximo do vídeo (500 MB) é regra do domínio, não configuração. As chaves que o `infra/` entrega ao pod estão em [`infra/README.md`](infra/README.md).

## Como rodar localmente

```bash
docker compose -f ../fiapx-infra/local/docker-compose.yml up -d --wait   # PostgreSQL e LocalStack (bucket, tópicos, filas)
./mvnw spring-boot:run -Dspring-boot.run.profiles=local                  # porta 8081
curl localhost:8081/actuator/health
```

Fluxo de ponta a ponta com `curl`, com o token de desenvolvimento (`../fiapx-infra/local/jwt/gerar-token-dev.sh`):

```bash
TOKEN=$(../fiapx-infra/local/jwt/gerar-token-dev.sh)
# 1. solicita o upload (a resposta traz a URL PUT e os cabeçalhos a enviar)
curl -s -X POST localhost:8081/api/videos -H "Authorization: Bearer $TOKEN" -H 'Content-Type: application/json' \
  -d '{"nomeArquivo":"aula.mp4","tamanhoBytes":1048576,"contentType":"video/mp4"}'
# 2. envia o arquivo com PUT na URL devolvida, com exatamente os cabeçalhos devolvidos
# 3. consulta o status: NA_FILA em segundos
curl -s localhost:8081/api/videos/<videoId> -H "Authorization: Bearer $TOKEN"
```

O Processador ainda não existe: nos testes e no `scripts/smoke-videos.sh` ele é simulado, com a publicação dos resultados no tópico `fiapx-processamento-eventos`. Swagger local: `/swagger-ui.html`.

## Como testar

```bash
./mvnw verify   # unitários, integração (Testcontainers + LocalStack), BDD e contratos; JaCoCo ≥ 80% de linhas
```

- **Domínio:** teste parametrizado com uma linha por célula da matriz estado × gatilho.
- **BDD:** [`processamento_video.feature`](src/test/resources/features/processamento_video.feature) (Cucumber), com o banco e o S3/SQS/SNS reais de teste e um relógio ajustável.
- **Contratos:** produtor (2 eventos), consumidor (os exemplos do contrato) e API (cada resposta validada contra o schema do OpenAPI).
- O CI (`ci / build`) roda tudo e a análise no SonarCloud, com espera do Quality Gate.
- `scripts/smoke-videos.sh`: o fluxo real no EKS pela URL do API Gateway, com o Processador simulado (usado na janela de integração).

## Infraestrutura

`infra/` (Terraform) cria, no CD, tudo o que é do serviço: ECR, RDS (módulo local `infra/modules/rds-postgres`), o bucket `fiapx-videos-<accountId>` (criado por CloudFormation, por causa da SCP do Academy), as 4 filas com DLQ e a assinatura do `fiapx-processamento-eventos`. Tudo é efêmero e some no `destruir-ambiente.sh`, que esvazia o bucket antes (`buckets_para_esvaziar`). O nome e o ARN do bucket ficam em `/fiapx/videos/` no SSM, para o Processador. Detalhes e o contrato com o CD em [`infra/README.md`](infra/README.md). Validação sem AWS: `terraform -chdir=infra init -backend=false && terraform -chdir=infra test`.

`k8s/`: 2 réplicas (HPA de 2 a 3 por CPU 70%), encerramento gracioso e `IngressRoute` em `PathPrefix(/api/videos)`.

## Deploy

O CD (`servico-cd.yml@v1`) roda depois do CI verde na `main`. Sem os secrets da AWS ou com o EKS desligado, termina verde sem deploy.

## Arquitetura

- Spring Boot 3.5, Java 21 (virtual threads), arquitetura hexagonal: `domain/`, `application/`, `adapters/in|out/`, `config/`.
- Autenticação: access token do Cognito validado pelo Resource Server (assinatura RS256, `iss`, `exp`, `token_use = access` e `client_id`). O ID token é recusado.
- Observabilidade: logs JSON com `correlationId` e `videoId` (nunca URL assinada, token ou e-mail); métricas `fiapx.videos.transicao`, `resultado_tardio`, `evento_ignorado`, `reconciliacao` e `fiapx.dlq.profundidade`.
- Mensageria: AWS SDK v2 direto (SNS e SQS).

## Decisões

ADRs no [`fiapx-arquitetura`](https://github.com/fiap-postech-hacka-lf/fiapx-arquitetura/tree/main/docs/adr): em especial H-03 (URLs pré-assinadas), H-04 (Cognito), H-08 (outbox e idempotência) e H-09 (estados, erros e reconciliação).
