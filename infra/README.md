# infra/ do serviço videos

Recursos do serviço: ECR, RDS Postgres (módulo local `modules/rds-postgres`), bucket de vídeos (stack do CloudFormation, por causa da SCP do Academy), 4 filas SQS (uploads e resultados, cada uma com DLQ) e a assinatura do `fiapx-processamento-eventos`. Tudo é efêmero: nasce no CD do Vídeos e morre no `destruir-ambiente`.

Validação sem AWS: `terraform -chdir=infra init -backend=false && terraform -chdir=infra test` (providers mockados; os testes do módulo do RDS rodam daqui). `terraform plan` local não roda com o ambiente desligado (faltam os `/fiapx/cluster/*`).

## Contrato com o CD (`servico-cd.yml@v1`)

O `infra/outputs.tf` precisa expor:

| Output | Tipo | Uso no CD |
|---|---|---|
| `ecr_repository_url` | `string` | Repositório da imagem (`fiapx-videos`) |
| `app_config` | `map(string)` | Vira o ConfigMap `fiapx-videos-config` |
| `app_secrets` | `map(string)`, `sensitive = true` | Vira o Secret `fiapx-videos-secret` (`SPRING_DATASOURCE_USERNAME` e `SPRING_DATASOURCE_PASSWORD`) |
| `buckets_para_esvaziar` | `list(string)` | Opcional, lido pelo `destruir-stack.sh` do `fiapx-infra`: esvazia cada bucket antes do `destroy` |

- Backend S3 configurado pelo CD: bucket `fiapx-tfstate-<accountId>`, key `fiapx-videos/terraform.tfstate`. O `backend.tf` fica só com `backend "s3" {}`.
- Provider AWS `~> 6.0`, `required_version = ">= 1.10.0, < 2.0.0"`.
- Parâmetros SSM em `/fiapx/<origem>/<nome>`.

## Chaves no `app_config`

As chaves do `app_config` viram variáveis de ambiente do pod (`envFrom`).

| Chave | Valor | Propriedade |
|---|---|---|
| `SPRING_DATASOURCE_URL` | `jdbc_url` do módulo do RDS (banco `videos`, `sslmode=require`) | `spring.datasource.url` |
| `AWS_REGION` | Região | `app.aws.region` |
| `COGNITO_ISSUER` | URL do user pool | `app.seguranca.issuer` (sem ela, todo token é recusado) |
| `COGNITO_CLIENT_IDS` | App clients aceitos, separados por vírgula | `app.seguranca.client-ids` |
| `APP_MESSAGING_CONSUMIDOR_FILAS` | URL da fila `fiapx-videos-resultados` | `app.messaging.consumidor.filas` |
| `APP_MESSAGING_DLQS` | URLs das 2 DLQs (uploads e resultados) | `app.messaging.dlqs` (gauge `fiapx.dlq.profundidade`) |
| `VIDEOS_BUCKET` | Bucket `fiapx-videos-<accountId>` | `fiapx.videos.bucket` |
| `VIDEOS_FILA_UPLOADS` | URL da fila `fiapx-videos-uploads` (consumidor próprio, fora do `APP_MESSAGING_CONSUMIDOR_FILAS`) | `fiapx.videos.fila-uploads` |
| `MESSAGING_DESTINO_<NOME>` | ARN do tópico ou URL da fila | declarada no `application.properties` do serviço como `app.messaging.destinos.<nome>=${MESSAGING_DESTINO_<NOME>:}` |

Os destinos usam variável explícita porque a ligação relaxada do Spring não preserva o `-` das chaves de mapa vindas de variáveis de ambiente (`video-eventos` viraria `video.eventos`).

No Vídeos, `MESSAGING_DESTINO_VIDEO_EVENTOS` recebe o ARN do tópico `fiapx-video-eventos`.
