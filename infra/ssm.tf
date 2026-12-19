# Lidos pelo infra/ do Processador (F4-j, ADR-H-14).
resource "aws_ssm_parameter" "bucket_nome" {
  name           = "/fiapx/videos/bucket-nome"
  type           = "String"
  insecure_value = local.bucket
}

resource "aws_ssm_parameter" "bucket_arn" {
  name           = "/fiapx/videos/bucket-arn"
  type           = "String"
  insecure_value = local.bucket_arn
}
