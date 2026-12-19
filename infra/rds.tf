# Módulo local (F4-a): só o Vídeos usa RDS (a Notificação usa DynamoDB).
module "db" {
  source = "./modules/rds-postgres"

  name_prefix = "fiapx-videos"
  # "identity" foi recusado como DBName na Fase 4 (palavra reservada); se "videos" também for
  # na janela, usar "videos_db": o SPRING_DATASOURCE_URL sai do output do módulo (QF4-03).
  db_name                    = "videos"
  vpc_id                     = data.aws_ssm_parameter.vpc_id.insecure_value
  subnet_ids                 = split(",", data.aws_ssm_parameter.subnet_ids.insecure_value)
  allowed_security_group_ids = [data.aws_ssm_parameter.node_security_group_id.insecure_value]
}
