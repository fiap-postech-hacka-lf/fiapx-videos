# Publicados pelo cluster (cluster.yml). Sem eles o servico-cd nem chega aqui: o porteiro pula o
# deploy com o EKS desligado.
data "aws_ssm_parameter" "vpc_id" {
  name = "/fiapx/cluster/vpc-id"
}

data "aws_ssm_parameter" "subnet_ids" {
  name = "/fiapx/cluster/subnet-ids"
}

data "aws_ssm_parameter" "node_security_group_id" {
  name = "/fiapx/cluster/node-security-group-id"
}

# Tópicos da stack mensageria (só os tópicos: as filas e as assinaturas são dos consumidores).
data "aws_ssm_parameter" "video_eventos_arn" {
  name = "/fiapx/mensageria/video-eventos-arn"
}

data "aws_ssm_parameter" "processamento_eventos_arn" {
  name = "/fiapx/mensageria/processamento-eventos-arn"
}

# Persistentes: identidade (Cognito) e borda (API Gateway).
data "aws_ssm_parameter" "issuer" {
  name = "/fiapx/identidade/issuer"
}

data "aws_ssm_parameter" "client_id_frontend" {
  name = "/fiapx/identidade/client-id-frontend"
}

data "aws_ssm_parameter" "client_id_testes" {
  name = "/fiapx/identidade/client-id-testes"
}

data "aws_ssm_parameter" "api_url" {
  name = "/fiapx/borda/api-url"
}

data "aws_caller_identity" "atual" {}
