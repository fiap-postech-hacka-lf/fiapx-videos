# Testes do infra/ com o provider aws mockado: nao precisa de credencial AWS nem do EKS.

mock_provider "aws" {
  override_data {
    target = data.aws_ssm_parameter.vpc_id
    values = { insecure_value = "vpc-0123456789abcdef0" }
  }
  override_data {
    target = data.aws_ssm_parameter.subnet_ids
    values = { insecure_value = "subnet-0aaaaaaaaaaaaaaaa,subnet-0bbbbbbbbbbbbbbbb" }
  }
  override_data {
    target = data.aws_ssm_parameter.node_security_group_id
    values = { insecure_value = "sg-0123456789abcdef0" }
  }
  override_data {
    target = data.aws_ssm_parameter.video_eventos_arn
    values = { insecure_value = "arn:aws:sns:us-east-1:123456789012:fiapx-video-eventos" }
  }
  override_data {
    target = data.aws_ssm_parameter.processamento_eventos_arn
    values = { insecure_value = "arn:aws:sns:us-east-1:123456789012:fiapx-processamento-eventos" }
  }
  override_data {
    target = data.aws_ssm_parameter.issuer
    values = { insecure_value = "https://cognito-idp.us-east-1.amazonaws.com/us-east-1_abc" }
  }
  override_data {
    target = data.aws_ssm_parameter.client_id_frontend
    values = { insecure_value = "clientefront" }
  }
  override_data {
    target = data.aws_ssm_parameter.client_id_testes
    values = { insecure_value = "clientetestes" }
  }
  override_data {
    target = data.aws_ssm_parameter.api_url
    values = { insecure_value = "https://abc123.execute-api.us-east-1.amazonaws.com/" }
  }
  override_data {
    target = data.aws_caller_identity.atual
    values = { account_id = "123456789012" }
  }
  override_resource {
    target = aws_cloudformation_stack.bucket
    values = {
      outputs = {
        Nome = "fiapx-videos-123456789012"
        Arn  = "arn:aws:s3:::fiapx-videos-123456789012"
      }
    }
  }
  # O mock gera o json das politicas aleatorio; os testes conferem os blocos statement.
  override_data {
    target = data.aws_iam_policy_document.somente_https
    values = { json = "{\"Version\":\"2012-10-17\",\"Statement\":[]}" }
  }
  override_data {
    target = data.aws_iam_policy_document.s3_envia
    values = { json = "{\"Version\":\"2012-10-17\",\"Statement\":[]}" }
  }
  override_data {
    target = data.aws_iam_policy_document.sns_envia
    values = { json = "{\"Version\":\"2012-10-17\",\"Statement\":[]}" }
  }
  # O mock gera ARNs aleatorios; com um formato valido o jsonencode das politicas passa.
  override_resource {
    target = aws_sqs_queue.uploads
    values = { arn = "arn:aws:sqs:us-east-1:123456789012:fiapx-videos-uploads" }
  }
  override_resource {
    target = aws_sqs_queue.resultados
    values = { arn = "arn:aws:sqs:us-east-1:123456789012:fiapx-videos-resultados" }
  }
}

mock_provider "random" {}

run "bucket_pelo_cloudformation" {
  command = apply

  assert {
    condition     = aws_cloudformation_stack.bucket.name == "fiapx-videos-bucket"
    error_message = "O bucket deve nascer da stack fiapx-videos-bucket."
  }

  assert {
    condition     = jsondecode(aws_cloudformation_stack.bucket.template_body).Resources.Bucket.Properties.BucketName == "fiapx-videos-123456789012"
    error_message = "O bucket deve se chamar fiapx-videos-<accountId>."
  }
}

run "bloqueio_publico_e_https" {
  command = apply

  assert {
    condition = alltrue([
      aws_s3_bucket_public_access_block.this.block_public_acls,
      aws_s3_bucket_public_access_block.this.block_public_policy,
      aws_s3_bucket_public_access_block.this.ignore_public_acls,
      aws_s3_bucket_public_access_block.this.restrict_public_buckets,
    ])
    error_message = "O Block Public Access deve ter as 4 opcoes ligadas."
  }

  assert {
    condition     = one(aws_s3_bucket_ownership_controls.this.rule).object_ownership == "BucketOwnerEnforced"
    error_message = "O bucket deve usar BucketOwnerEnforced."
  }

  assert {
    condition     = one(one(aws_s3_bucket_server_side_encryption_configuration.this.rule).apply_server_side_encryption_by_default).sse_algorithm == "AES256"
    error_message = "O bucket deve usar SSE-S3 (AES256)."
  }

  assert {
    condition = (
      length(data.aws_iam_policy_document.somente_https.statement) == 1 &&
      one(data.aws_iam_policy_document.somente_https.statement).effect == "Deny" &&
      one(one(data.aws_iam_policy_document.somente_https.statement).condition).variable == "aws:SecureTransport" &&
      toset(one(one(data.aws_iam_policy_document.somente_https.statement).condition).values) == toset(["false"])
    )
    error_message = "A politica deve negar todo acesso sem HTTPS."
  }
}

run "cors_com_as_duas_origens" {
  command = apply

  assert {
    condition = (
      one(aws_s3_bucket_cors_configuration.this.cors_rule).allowed_origins == toset(["https://abc123.execute-api.us-east-1.amazonaws.com", "http://localhost:5173"])
    )
    error_message = "CORS: origens devem ser a da borda (so esquema e host) e o localhost:5173."
  }

  assert {
    condition     = one(aws_s3_bucket_cors_configuration.this.cors_rule).allowed_methods == toset(["PUT", "GET"])
    error_message = "CORS: so PUT e GET."
  }

  assert {
    condition     = one(aws_s3_bucket_cors_configuration.this.cors_rule).allowed_headers == toset(["Content-Type", "If-None-Match"])
    error_message = "CORS: cabecalhos Content-Type e If-None-Match."
  }

  assert {
    condition     = one(aws_s3_bucket_cors_configuration.this.cors_rule).expose_headers == toset(["ETag"]) && one(aws_s3_bucket_cors_configuration.this.cors_rule).max_age_seconds == 300
    error_message = "CORS: expoe ETag e max_age 300."
  }
}

run "lifecycle_de_7_dias" {
  command = apply

  assert {
    condition = (
      { for r in aws_s3_bucket_lifecycle_configuration.this.rule : one(r.filter).prefix => one(r.expiration).days if length(r.expiration) > 0 }
      == { "videos/" = 7, "zips/" = 7 }
    )
    error_message = "Os prefixos videos/ e zips/ expiram em 7 dias."
  }

  assert {
    condition = anytrue([
      for r in aws_s3_bucket_lifecycle_configuration.this.rule :
      one(r.abort_incomplete_multipart_upload).days_after_initiation == 1 if length(r.abort_incomplete_multipart_upload) > 0
    ])
    error_message = "Multipart incompleto deve ser abortado em 1 dia."
  }
}

run "notificacao_so_do_prefixo_videos" {
  command = apply

  assert {
    condition     = length(aws_s3_bucket_notification.uploads.queue) == 1 && one(aws_s3_bucket_notification.uploads.queue).filter_prefix == "videos/"
    error_message = "Uma unica notificacao, no prefixo videos/ (zips/ nao pode gerar evento)."
  }

  assert {
    condition     = one(aws_s3_bucket_notification.uploads.queue).events == toset(["s3:ObjectCreated:*"])
    error_message = "A notificacao e s3:ObjectCreated:*."
  }

  assert {
    condition = (
      toset(one(one(data.aws_iam_policy_document.s3_envia.statement).principals).identifiers) == toset(["s3.amazonaws.com"]) &&
      anytrue([for c in one(data.aws_iam_policy_document.s3_envia.statement).condition : c.variable == "aws:SourceAccount" && toset(c.values) == toset(["123456789012"])]) &&
      anytrue([for c in one(data.aws_iam_policy_document.s3_envia.statement).condition : c.variable == "aws:SourceArn" && toset(c.values) == toset(["arn:aws:s3:::fiapx-videos-123456789012"])])
    )
    error_message = "A queue policy da fila de uploads libera so o S3 da conta."
  }
}

run "filas_criptografadas_e_com_dlq" {
  command = apply

  assert {
    condition = alltrue([
      for q in [aws_sqs_queue.uploads, aws_sqs_queue.uploads_dlq, aws_sqs_queue.resultados, aws_sqs_queue.resultados_dlq] :
      q.sqs_managed_sse_enabled == true
    ])
    error_message = "Todas as filas usam SSE-SQS."
  }

  assert {
    condition = alltrue([
      for q in [aws_sqs_queue.uploads, aws_sqs_queue.uploads_dlq, aws_sqs_queue.resultados, aws_sqs_queue.resultados_dlq] :
      q.message_retention_seconds == 1209600
    ])
    error_message = "Retencao de 14 dias em todas as filas."
  }

  assert {
    condition = (
      aws_sqs_queue.uploads.visibility_timeout_seconds == 60 && aws_sqs_queue.resultados.visibility_timeout_seconds == 60 &&
      aws_sqs_queue.uploads.receive_wait_time_seconds == 20 && aws_sqs_queue.resultados.receive_wait_time_seconds == 20
    )
    error_message = "Visibilidade de 60 s e long polling de 20 s."
  }

  assert {
    condition     = jsondecode(aws_sqs_queue.uploads.redrive_policy).maxReceiveCount == 3
    error_message = "A fila de uploads vai para a DLQ no 3o recebimento."
  }

  assert {
    condition     = jsondecode(aws_sqs_queue.resultados.redrive_policy).maxReceiveCount == 5
    error_message = "A fila de resultados vai para a DLQ no 5o recebimento."
  }
}

run "assinatura_filtrada_e_raw" {
  command = apply

  assert {
    condition     = aws_sns_topic_subscription.resultados.raw_message_delivery == true && aws_sns_topic_subscription.resultados.protocol == "sqs"
    error_message = "A assinatura entrega raw, em fila SQS."
  }

  assert {
    condition     = jsondecode(aws_sns_topic_subscription.resultados.filter_policy).type == ["ProcessamentoIniciado", "ProcessamentoConcluido", "ProcessamentoFalhou"]
    error_message = "O filtro deixa passar so os 3 tipos de resultado."
  }

  assert {
    condition     = toset(one(one(data.aws_iam_policy_document.sns_envia.statement).condition).values) == toset(["arn:aws:sns:us-east-1:123456789012:fiapx-processamento-eventos"])
    error_message = "A queue policy da fila de resultados libera so o topico do processamento."
  }
}

run "ssm_para_o_processador" {
  command = apply

  assert {
    condition     = aws_ssm_parameter.bucket_nome.name == "/fiapx/videos/bucket-nome" && aws_ssm_parameter.bucket_arn.name == "/fiapx/videos/bucket-arn"
    error_message = "Os parametros para o Processador sao /fiapx/videos/bucket-nome e bucket-arn."
  }
}

run "contrato_infra_cd" {
  command = apply

  assert {
    condition = toset(keys(output.app_config)) == toset([
      "SPRING_DATASOURCE_URL", "AWS_REGION", "COGNITO_ISSUER", "COGNITO_CLIENT_IDS",
      "APP_MESSAGING_CONSUMIDOR_FILAS", "APP_MESSAGING_DLQS", "MESSAGING_DESTINO_VIDEO_EVENTOS",
      "VIDEOS_BUCKET", "VIDEOS_FILA_UPLOADS",
    ])
    error_message = "app_config deve ter as 9 chaves do README do infra/."
  }

  assert {
    condition     = toset(keys(output.app_secrets)) == toset(["SPRING_DATASOURCE_USERNAME", "SPRING_DATASOURCE_PASSWORD"])
    error_message = "app_secrets deve ter so usuario e senha do banco."
  }

  assert {
    condition     = startswith(output.app_config.SPRING_DATASOURCE_URL, "jdbc:postgresql://") && endswith(output.app_config.SPRING_DATASOURCE_URL, "/videos?sslmode=require")
    error_message = "SPRING_DATASOURCE_URL vem do modulo (banco videos, sslmode=require)."
  }

  assert {
    condition     = output.app_config.COGNITO_CLIENT_IDS == "clientefront,clientetestes"
    error_message = "COGNITO_CLIENT_IDS deve ter os 2 clients."
  }

  assert {
    condition     = length(split(",", output.app_config.APP_MESSAGING_DLQS)) == 2 && !strcontains(output.app_config.APP_MESSAGING_CONSUMIDOR_FILAS, ",")
    error_message = "Uma fila de resultados consumida e 2 DLQs."
  }

  assert {
    condition     = output.app_config.VIDEOS_BUCKET == "fiapx-videos-123456789012" && output.buckets_para_esvaziar == ["fiapx-videos-123456789012"]
    error_message = "buckets_para_esvaziar deve listar o bucket."
  }

  assert {
    condition     = output.app_config.MESSAGING_DESTINO_VIDEO_EVENTOS == "arn:aws:sns:us-east-1:123456789012:fiapx-video-eventos"
    error_message = "O destino de publicacao e o topico fiapx-video-eventos."
  }
}

run "ecr_do_servico" {
  command = apply

  assert {
    condition     = aws_ecr_repository.this.name == "fiapx-videos" && aws_ecr_repository.this.force_delete == true && aws_ecr_repository.this.image_tag_mutability == "MUTABLE"
    error_message = "ECR fiapx-videos, mutavel e com force_delete."
  }
}

# Modulo do RDS (F4-a): testado daqui, porque o CI so roda os testes do diretorio infra/.
run "rds_nomes_e_url" {
  command = apply
  module {
    source = "./modules/rds-postgres"
  }

  variables {
    name_prefix                = "fiapx-videos"
    db_name                    = "videos"
    vpc_id                     = "vpc-0123456789abcdef0"
    subnet_ids                 = ["subnet-aaaaaaaaaaaaaaaaa", "subnet-bbbbbbbbbbbbbbbbb"]
    allowed_security_group_ids = ["sg-0123456789abcdef0"]
  }

  assert {
    condition = (
      aws_db_instance.this.identifier == "fiapx-videos-db" &&
      aws_db_subnet_group.this.name == "fiapx-videos-db" &&
      aws_security_group.this.name == "fiapx-videos-db" &&
      aws_secretsmanager_secret.this.name == "fiapx-videos-db"
    )
    error_message = "Os recursos do RDS se chamam <prefixo>-db."
  }

  assert {
    condition     = startswith(output.jdbc_url, "jdbc:postgresql://") && endswith(output.jdbc_url, ":5432/videos?sslmode=require")
    error_message = "A jdbc_url aponta para o banco videos com sslmode=require."
  }
}

run "rds_privado_e_efemero" {
  command = apply
  module {
    source = "./modules/rds-postgres"
  }

  variables {
    name_prefix                = "fiapx-videos"
    db_name                    = "videos"
    vpc_id                     = "vpc-0123456789abcdef0"
    subnet_ids                 = ["subnet-aaaaaaaaaaaaaaaaa", "subnet-bbbbbbbbbbbbbbbbb"]
    allowed_security_group_ids = ["sg-0123456789abcdef0", "sg-0fedcba9876543210"]
  }

  assert {
    condition = (
      aws_db_instance.this.publicly_accessible == false &&
      aws_db_instance.this.storage_encrypted == true &&
      aws_db_instance.this.instance_class == "db.t3.micro" &&
      aws_db_instance.this.allocated_storage == 20 &&
      aws_db_instance.this.skip_final_snapshot == true &&
      aws_db_instance.this.backup_retention_period == 0
    )
    error_message = "RDS privado, criptografado, db.t3.micro de 20 GB, sem snapshot final nem backup."
  }

  assert {
    condition     = aws_secretsmanager_secret.this.recovery_window_in_days == 0
    error_message = "O secret precisa de recovery_window_in_days = 0 (destroy a cada janela)."
  }

  assert {
    condition = (
      length(aws_vpc_security_group_ingress_rule.this) == 2 &&
      alltrue([for r in aws_vpc_security_group_ingress_rule.this : r.cidr_ipv4 == null && r.from_port == 5432 && r.to_port == 5432])
    )
    error_message = "Uma regra por SG permitido, so na porta 5432 e nunca por CIDR."
  }
}

run "rds_rejeita_prefixo_invalido" {
  command = plan
  module {
    source = "./modules/rds-postgres"
  }

  variables {
    name_prefix                = "Fiapx_Videos"
    db_name                    = "videos"
    vpc_id                     = "vpc-0123456789abcdef0"
    subnet_ids                 = ["subnet-aaaaaaaaaaaaaaaaa", "subnet-bbbbbbbbbbbbbbbbb"]
    allowed_security_group_ids = ["sg-0123456789abcdef0"]
  }

  expect_failures = [var.name_prefix]
}

run "rds_rejeita_uma_subnet_so" {
  command = plan
  module {
    source = "./modules/rds-postgres"
  }

  variables {
    name_prefix                = "fiapx-videos"
    db_name                    = "videos"
    vpc_id                     = "vpc-0123456789abcdef0"
    subnet_ids                 = ["subnet-aaaaaaaaaaaaaaaaa"]
    allowed_security_group_ids = ["sg-0123456789abcdef0"]
  }

  expect_failures = [var.subnet_ids]
}
