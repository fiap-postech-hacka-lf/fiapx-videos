# Uploads: aviso do S3 (ObjectCreated). 3 recebimentos e vai para a DLQ.
resource "aws_sqs_queue" "uploads_dlq" {
  name                      = "fiapx-videos-uploads-dlq"
  message_retention_seconds = 1209600
  sqs_managed_sse_enabled   = true
}

resource "aws_sqs_queue" "uploads" {
  name                       = "fiapx-videos-uploads"
  visibility_timeout_seconds = 60
  message_retention_seconds  = 1209600
  receive_wait_time_seconds  = 20
  sqs_managed_sse_enabled    = true

  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.uploads_dlq.arn
    maxReceiveCount     = 3
  })
}

data "aws_iam_policy_document" "s3_envia" {
  statement {
    sid       = "PermiteOS3"
    actions   = ["sqs:SendMessage"]
    resources = [aws_sqs_queue.uploads.arn]
    principals {
      type        = "Service"
      identifiers = ["s3.amazonaws.com"]
    }
    condition {
      test     = "ArnEquals"
      variable = "aws:SourceArn"
      values   = [local.bucket_arn]
    }
    condition {
      test     = "StringEquals"
      variable = "aws:SourceAccount"
      values   = [data.aws_caller_identity.atual.account_id]
    }
  }
}

resource "aws_sqs_queue_policy" "uploads" {
  queue_url = aws_sqs_queue.uploads.id
  policy    = data.aws_iam_policy_document.s3_envia.json
}

# Resultados: eventos do Processador. 5 recebimentos e vai para a DLQ.
resource "aws_sqs_queue" "resultados_dlq" {
  name                      = "fiapx-videos-resultados-dlq"
  message_retention_seconds = 1209600
  sqs_managed_sse_enabled   = true
}

resource "aws_sqs_queue" "resultados" {
  name                       = "fiapx-videos-resultados"
  visibility_timeout_seconds = 60
  message_retention_seconds  = 1209600
  receive_wait_time_seconds  = 20
  sqs_managed_sse_enabled    = true

  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.resultados_dlq.arn
    maxReceiveCount     = 5
  })
}

data "aws_iam_policy_document" "sns_envia" {
  statement {
    sid       = "PermiteOTopicoDoProcessamento"
    actions   = ["sqs:SendMessage"]
    resources = [aws_sqs_queue.resultados.arn]
    principals {
      type        = "Service"
      identifiers = ["sns.amazonaws.com"]
    }
    condition {
      test     = "ArnEquals"
      variable = "aws:SourceArn"
      values   = [data.aws_ssm_parameter.processamento_eventos_arn.insecure_value]
    }
  }
}

resource "aws_sqs_queue_policy" "resultados" {
  queue_url = aws_sqs_queue.resultados.id
  policy    = data.aws_iam_policy_document.sns_envia.json
}

# Entrega raw: o Processador publica com os atributos type e version (eventos.md).
resource "aws_sns_topic_subscription" "resultados" {
  topic_arn            = data.aws_ssm_parameter.processamento_eventos_arn.insecure_value
  protocol             = "sqs"
  endpoint             = aws_sqs_queue.resultados.arn
  raw_message_delivery = true
  filter_policy = jsonencode({
    type = ["ProcessamentoIniciado", "ProcessamentoConcluido", "ProcessamentoFalhou"]
  })
  depends_on = [aws_sqs_queue_policy.resultados]
}
