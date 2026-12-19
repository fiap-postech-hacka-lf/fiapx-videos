# Contrato infra -> CD: o servico-cd.yml lê ecr_repository_url, app_config e app_secrets.
# buckets_para_esvaziar é lido pelo destruir-stack.sh do fiapx-infra (F4-c).

output "ecr_repository_url" {
  description = "Repositório da imagem do serviço."
  value       = aws_ecr_repository.this.repository_url
}

output "app_config" {
  description = "Vira o ConfigMap fiapx-videos-config."
  value = {
    SPRING_DATASOURCE_URL = module.db.jdbc_url
    AWS_REGION            = var.aws_region

    COGNITO_ISSUER     = data.aws_ssm_parameter.issuer.insecure_value
    COGNITO_CLIENT_IDS = "${data.aws_ssm_parameter.client_id_frontend.insecure_value},${data.aws_ssm_parameter.client_id_testes.insecure_value}"

    # Só a fila de resultados passa pelo SqsConsumidor; a de uploads tem consumidor próprio.
    APP_MESSAGING_CONSUMIDOR_FILAS  = aws_sqs_queue.resultados.url
    APP_MESSAGING_DLQS              = "${aws_sqs_queue.uploads_dlq.url},${aws_sqs_queue.resultados_dlq.url}"
    MESSAGING_DESTINO_VIDEO_EVENTOS = data.aws_ssm_parameter.video_eventos_arn.insecure_value

    VIDEOS_BUCKET       = local.bucket
    VIDEOS_FILA_UPLOADS = aws_sqs_queue.uploads.url
  }
}

output "app_secrets" {
  description = "Vira o Secret fiapx-videos-secret."
  sensitive   = true
  value = {
    SPRING_DATASOURCE_USERNAME = module.db.username
    SPRING_DATASOURCE_PASSWORD = module.db.password
  }
}

output "buckets_para_esvaziar" {
  description = "Buckets que o destroy não apaga cheios."
  value       = [local.bucket]
}
