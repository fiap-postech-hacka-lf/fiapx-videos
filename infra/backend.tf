# Configurado pelo servico-cd.yml com -backend-config (bucket fiapx-tfstate-<accountId>,
# key fiapx-videos/terraform.tfstate, region us-east-1, use_lockfile=true).
terraform {
  backend "s3" {}
}
