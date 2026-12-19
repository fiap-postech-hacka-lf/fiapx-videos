# Bucket efêmero (F4-b): nasce no CD do Vídeos e morre no destruir-ambiente.
# A SCP do Academy nega s3:GetBucketObjectLockConfiguration, que o provider lê em todo
# aws_s3_bucket: o bucket é criado pelo CloudFormation (nenhum aws_s3_bucket aqui).
# O destruir-stack.sh o esvazia antes do destroy (output buckets_para_esvaziar).
resource "aws_cloudformation_stack" "bucket" {
  name = "fiapx-videos-bucket"
  template_body = jsonencode({
    Resources = {
      Bucket = {
        Type       = "AWS::S3::Bucket"
        Properties = { BucketName = "fiapx-videos-${data.aws_caller_identity.atual.account_id}" }
      }
    }
    Outputs = {
      Nome = { Value = { Ref = "Bucket" } }
      Arn  = { Value = { "Fn::GetAtt" = ["Bucket", "Arn"] } }
    }
  })
}

locals {
  bucket     = aws_cloudformation_stack.bucket.outputs["Nome"]
  bucket_arn = aws_cloudformation_stack.bucket.outputs["Arn"]
  # CORS pede só esquema e host: a URL da borda pode vir com caminho ou barra no fim.
  origem_borda = regex("^https?://[^/]+", data.aws_ssm_parameter.api_url.insecure_value)
}

resource "aws_s3_bucket_public_access_block" "this" {
  bucket                  = local.bucket
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

# QF4-04: se a SCP recusar este recurso ou o lifecycle, eles vão para as Properties do template.
resource "aws_s3_bucket_ownership_controls" "this" {
  bucket = local.bucket
  rule {
    object_ownership = "BucketOwnerEnforced"
  }
  depends_on = [aws_s3_bucket_public_access_block.this]
}

resource "aws_s3_bucket_server_side_encryption_configuration" "this" {
  bucket = local.bucket
  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
  depends_on = [aws_s3_bucket_ownership_controls.this]
}

data "aws_iam_policy_document" "somente_https" {
  statement {
    sid       = "SomenteHttps"
    effect    = "Deny"
    actions   = ["s3:*"]
    resources = [local.bucket_arn, "${local.bucket_arn}/*"]
    principals {
      type        = "*"
      identifiers = ["*"]
    }
    condition {
      test     = "Bool"
      variable = "aws:SecureTransport"
      values   = ["false"]
    }
  }
}

resource "aws_s3_bucket_policy" "this" {
  bucket     = local.bucket
  policy     = data.aws_iam_policy_document.somente_https.json
  depends_on = [aws_s3_bucket_server_side_encryption_configuration.this]
}

# O navegador envia Content-Type e If-None-Match; Content-Length ele mesmo calcula.
resource "aws_s3_bucket_cors_configuration" "this" {
  bucket = local.bucket
  cors_rule {
    allowed_origins = [local.origem_borda, "http://localhost:5173"]
    allowed_methods = ["PUT", "GET"]
    allowed_headers = ["Content-Type", "If-None-Match"]
    expose_headers  = ["ETag"]
    max_age_seconds = 300
  }
  depends_on = [aws_s3_bucket_policy.this]
}

# Retenção de 7 dias (a mesma do domínio) e limpeza de multipart abandonado.
resource "aws_s3_bucket_lifecycle_configuration" "this" {
  bucket = local.bucket

  rule {
    id     = "videos-7-dias"
    status = "Enabled"
    filter {
      prefix = "videos/"
    }
    expiration {
      days = 7
    }
  }

  rule {
    id     = "zips-7-dias"
    status = "Enabled"
    filter {
      prefix = "zips/"
    }
    expiration {
      days = 7
    }
  }

  rule {
    id     = "abortar-multipart"
    status = "Enabled"
    filter {}
    abort_incomplete_multipart_upload {
      days_after_initiation = 1
    }
  }

  depends_on = [aws_s3_bucket_cors_configuration.this]
}

# Aviso de upload concluído: ObjectCreated em videos/ -> fila de uploads (a T3.09 provou o fluxo).
resource "aws_s3_bucket_notification" "uploads" {
  bucket = local.bucket
  queue {
    queue_arn     = aws_sqs_queue.uploads.arn
    events        = ["s3:ObjectCreated:*"]
    filter_prefix = "videos/"
  }
  depends_on = [aws_sqs_queue_policy.uploads, aws_s3_bucket_lifecycle_configuration.this]
}
