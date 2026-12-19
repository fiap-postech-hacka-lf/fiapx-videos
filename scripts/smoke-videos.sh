#!/usr/bin/env bash
# Smoke do serviço de vídeos no EKS, pela URL do API Gateway: itens 5 a 18 do DoD da F4.
# O Processador ainda não existe (nasce na F5): o script o SIMULA com a AWS CLI, publicando
# ProcessamentoIniciado/Concluido/Falhou no tópico fiapx-processamento-eventos a partir dos
# exemplos do contrato, e enviando um zip pequeno para zips/{usuarioId}/{videoId}/frames.zip.
# Os eventos do Vídeos são observados numa fila temporária (fiapx-f4-observador), criada no
# início e apagada no fim, inclusive se o script falhar.
#
# Uso: scripts/smoke-videos.sh | tee /home/rede/git/hacka-fase5/evidencias/F4/smoke-videos.txt
# Pré-requisitos: AWS CLI com credenciais do Academy, jq, curl, python3, o ambiente de pé
#   (subir-ambiente.sh) e o ~/.config/fiapx/ambiente.env do token-teste.sh. kubectl é opcional:
#   sem ele, os itens 17 e 18 saem como SKIP.
# Lê do SSM: /fiapx/borda/api-url, /fiapx/cluster/nlb-dns, /fiapx/videos/bucket-nome e
#   /fiapx/mensageria/{video,processamento}-eventos-arn. Usuários de teste 01 e 02.
# Imprime PASS/FAIL por item. NUNCA imprime token nem URL assinada: só o host e o caminho.
# Saída: 0 se tudo passar, 1 se alguma verificação falhar, 2 se faltar pré-requisito.
# Variáveis: AWS_REGION (padrão us-east-1), FIAPX_INFRA_DIR (padrão ../fiapx-infra),
#   NAMESPACE (padrão fiapx), PRAZO_STATUS (segundos para esperar uma transição; padrão 30)
set -euo pipefail

DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
RAIZ="$(dirname "$DIR")"
INFRA="${FIAPX_INFRA_DIR:-$(dirname "$RAIZ")/fiapx-infra}"
EXEMPLOS="$RAIZ/src/test/resources/contratos/exemplos"
export AWS_DEFAULT_REGION="${AWS_REGION:-us-east-1}"
export AWS_PAGER=""
NAMESPACE="${NAMESPACE:-fiapx}"
PRAZO_STATUS="${PRAZO_STATUS:-30}"
FILA_OBSERVADORA="fiapx-f4-observador"

case "${1:-}" in
  -h|--help) sed -n '2,/^set -euo/p' "$0" | grep '^#' | sed 's/^# \{0,1\}//'; exit 0 ;;
  "") ;;
  *) echo "Argumento desconhecido: $1" >&2; exit 2 ;;
esac

for cmd in aws jq curl python3; do
  command -v "$cmd" > /dev/null || { echo "Falta o comando: $cmd" >&2; exit 2; }
done
[[ -x "$INFRA/scripts/token-teste.sh" ]] || { echo "token-teste.sh não encontrado em $INFRA/scripts (FIAPX_INFRA_DIR)" >&2; exit 2; }
[[ -d "$EXEMPLOS" ]] || { echo "Exemplos do contrato não encontrados em $EXEMPLOS" >&2; exit 2; }

TMP=$(mktemp -d)
umask 077
OBSERVADORA_URL=""
ASSINATURA_ARN=""

limpar() {
  local codigo=$?
  set +e
  if [[ -n "$ASSINATURA_ARN" ]]; then
    aws sns unsubscribe --subscription-arn "$ASSINATURA_ARN" > /dev/null 2>&1
  fi
  if [[ -n "$OBSERVADORA_URL" ]]; then
    aws sqs delete-queue --queue-url "$OBSERVADORA_URL" > /dev/null 2>&1 \
      && echo "Fila $FILA_OBSERVADORA apagada." \
      || echo "ATENÇÃO: apague a fila $FILA_OBSERVADORA à mão (aws sqs delete-queue)." >&2
  fi
  rm -rf "$TMP"
  exit "$codigo"
}
trap limpar EXIT

ssm() { aws ssm get-parameter --name "$1" --query Parameter.Value --output text; }
novo_uuid() { uuidgen 2> /dev/null | tr '[:upper:]' '[:lower:]' || cat /proc/sys/kernel/random/uuid; }
agora() { date -u +%Y-%m-%dT%H:%M:%S.000Z; }
# Mostra só host e caminho: a query de uma URL assinada carrega a assinatura.
url_curta() { sed -E 's#^(https?://[^/?]+)([^?]*).*#\1\2#' <<< "$1"; }

FALHAS=0
pass() { printf 'PASS  %-4s %s (%s)\n' "$1" "$2" "$3"; }
fail() { printf 'FAIL  %-4s %s (%s)\n' "$1" "$2" "$3"; FALHAS=$((FALHAS + 1)); }
skip() { printf 'SKIP  %-4s %s (%s)\n' "$1" "$2" "$3"; }
# verificar <item> <descrição> <detalhe> <comando...>: PASS se o comando sair com 0.
verificar() {
  local item="$1" descricao="$2" detalhe="$3"
  shift 3
  if "$@"; then pass "$item" "$descricao" "$detalhe"; else fail "$item" "$descricao" "$detalhe"; fi
}

API=$(ssm /fiapx/borda/api-url)
API="${API%/}"
NLB=$(ssm /fiapx/cluster/nlb-dns)
BUCKET=$(ssm /fiapx/videos/bucket-nome)
TOPICO_VIDEO=$(ssm /fiapx/mensageria/video-eventos-arn)
TOPICO_PROC=$(ssm /fiapx/mensageria/processamento-eventos-arn)
CONTA=$(aws sts get-caller-identity --query Account --output text)

# O token vai num arquivo de configuração do curl (0600), nunca na linha de comando.
for nn in 01 02; do
  token=$("$INFRA/scripts/token-teste.sh" "$nn")
  printf 'header = "Authorization: Bearer %s"\n' "$token" > "$TMP/auth$nn.cfg"
done
unset token

echo "API: $API"
echo "NLB: http://$NLB"
echo "Bucket: $BUCKET"
echo

# api <nome> <usuário NN|-> <método> <caminho> [args do curl...]: imprime o status; corpo em
# $TMP/<nome>.corpo e cabeçalhos em $TMP/<nome>.cab.
api() {
  local nome="$1" nn="$2" metodo="$3" caminho="$4" auth=()
  shift 4
  [[ "$nn" == "-" ]] || auth=(-K "$TMP/auth$nn.cfg")
  curl --silent --show-error --max-time 30 --request "$metodo" \
    --output "$TMP/$nome.corpo" --dump-header "$TMP/$nome.cab" --write-out '%{http_code}' \
    ${auth[@]+"${auth[@]}"} "$@" "$API$caminho" || true
}

# esperar_status <usuário> <videoId> <status> [prazo]: 0 se o vídeo chegar ao status a tempo.
esperar_status() {
  local nn="$1" id="$2" esperado="$3" prazo="${4:-$PRAZO_STATUS}" fim atual
  fim=$((SECONDS + prazo))
  while ((SECONDS < fim)); do
    api espera "$nn" GET "/api/videos/$id" > /dev/null
    atual=$(jq -r '.status // empty' "$TMP/espera.corpo" 2> /dev/null || true)
    [[ "$atual" == "$esperado" ]] && return 0
    sleep 2
  done
  return 1
}

# --- Observador dos eventos do Vídeos ---------------------------------------------------
echo "== Preparação: fila observadora $FILA_OBSERVADORA no tópico fiapx-video-eventos"
OBSERVADORA_URL=$(aws sqs create-queue --queue-name "$FILA_OBSERVADORA" --query QueueUrl --output text)
OBSERVADORA_ARN=$(aws sqs get-queue-attributes --queue-url "$OBSERVADORA_URL" \
  --attribute-names QueueArn --query Attributes.QueueArn --output text)
jq -n --arg arn "$OBSERVADORA_ARN" --arg topico "$TOPICO_VIDEO" '{
  Policy: ({Version: "2012-10-17", Statement: [{Effect: "Allow", Principal: {Service: "sns.amazonaws.com"},
    Action: "sqs:SendMessage", Resource: $arn, Condition: {ArnEquals: {"aws:SourceArn": $topico}}}]} | tojson),
  ReceiveMessageWaitTimeSeconds: "5"}' > "$TMP/fila-attrs.json"
aws sqs set-queue-attributes --queue-url "$OBSERVADORA_URL" --attributes "file://$TMP/fila-attrs.json"
ASSINATURA_ARN=$(aws sns subscribe --topic-arn "$TOPICO_VIDEO" --protocol sqs \
  --notification-endpoint "$OBSERVADORA_ARN" --attributes RawMessageDelivery=true \
  --return-subscription-arn --query SubscriptionArn --output text)
echo

# coletar_eventos: lê a fila observadora e acrescenta os corpos em $TMP/eventos.jsonl.
coletar_eventos() {
  local resposta
  resposta=$(aws sqs receive-message --queue-url "$OBSERVADORA_URL" --max-number-of-messages 10 \
    --wait-time-seconds 5 --output json) || return 0
  [[ -n "$resposta" ]] || return 0
  jq -c '.Messages[]? | .Body | fromjson' <<< "$resposta" >> "$TMP/eventos.jsonl"
  jq -r '.Messages[]? | [.MessageId, .ReceiptHandle] | @tsv' <<< "$resposta" | while IFS=$'\t' read -r _ recibo; do
    aws sqs delete-message --queue-url "$OBSERVADORA_URL" --receipt-handle "$recibo" > /dev/null
  done
}
touch "$TMP/eventos.jsonl"

# achar_evento <tipo> <videoId> <tentativa> [prazo]: imprime o envelope; 1 se não aparecer.
achar_evento() {
  local tipo="$1" id="$2" tentativa="$3" prazo="${4:-$PRAZO_STATUS}" fim achado
  fim=$((SECONDS + prazo))
  while true; do
    achado=$(jq -c --arg t "$tipo" --arg v "$id" --argjson n "$tentativa" \
      'select(.type == $t and .videoId == $v and .payload.tentativa == $n)' "$TMP/eventos.jsonl" | head -n1)
    if [[ -n "$achado" ]]; then
      echo "$achado"
      return 0
    fi
    ((SECONDS < fim)) || return 1
    coletar_eventos
  done
}

# --- Simulação do Processador -----------------------------------------------------------
# publicar_resultado <tipo> <videoId> <tentativa> <correlationId> <causationId> [filtro jq extra]
publicar_resultado() {
  local tipo="$1" id="$2" tentativa="$3" corr="$4" causa="$5" extra="${6:-.}" arquivo
  case "$tipo" in
    ProcessamentoIniciado) arquivo="ProcessamentoIniciado.v1.json" ;;
    ProcessamentoConcluido) arquivo="ProcessamentoConcluido.v1.json" ;;
    ProcessamentoFalhou) arquivo="ProcessamentoFalhou.v1.json" ;;
    *) echo "tipo desconhecido: $tipo" >&2; return 1 ;;
  esac
  jq --arg v "$id" --arg m "$(novo_uuid)" --arg c "$corr" --arg k "$causa" --arg ts "$(agora)" \
    --argjson n "$tentativa" \
    '.messageId = $m | .correlationId = $c | .causationId = $k | .occurredAt = $ts | .videoId = $v
     | .payload.videoId = $v | .payload.tentativa = $n
     | (if .payload.iniciadoEm then .payload.iniciadoEm = $ts else . end)
     | (if .payload.concluidoEm then .payload.concluidoEm = $ts else . end)
     | (if .payload.falhouEm then .payload.falhouEm = $ts else . end)' \
    "$EXEMPLOS/$arquivo" | jq "$extra" > "$TMP/resultado.json"
  jq -n --arg t "$tipo" '{type: {DataType: "String", StringValue: $t}, version: {DataType: "Number", StringValue: "1"}}' \
    > "$TMP/atributos.json"
  aws sns publish --topic-arn "$TOPICO_PROC" --message "file://$TMP/resultado.json" \
    --message-attributes "file://$TMP/atributos.json" --query MessageId --output text > /dev/null
}

# --- Arquivos de teste --------------------------------------------------------------------
# Os bytes não importam (o Processador é simulado), mas o tamanho é assinado na URL.
TAMANHO=65536
head -c "$TAMANHO" /dev/urandom > "$TMP/video.mp4"
head -c $((TAMANHO + 1)) /dev/urandom > "$TMP/video-maior.mp4"
mkdir "$TMP/frames"
head -c 2048 /dev/urandom > "$TMP/frames/frame-0001.jpg"
head -c 2048 /dev/urandom > "$TMP/frames/frame-0002.jpg"
(cd "$TMP/frames" && python3 -I -m zipfile -c "$TMP/frames.zip" frame-0001.jpg frame-0002.jpg)
TAMANHO_ZIP=$(wc -c < "$TMP/frames.zip" | tr -d ' ')

# solicitar <nome> <usuário> : POST /api/videos de um mp4 de $TAMANHO bytes; imprime o status.
solicitar() {
  local nome="$1" nn="$2" corpo
  corpo=$(jq -n --argjson t "$TAMANHO" '{nomeArquivo: "smoke-f4.mp4", tamanhoBytes: $t, contentType: "video/mp4"}')
  api "$nome" "$nn" POST /api/videos -H 'Content-Type: application/json' --data "$corpo"
}

# enviar <nome> <arquivo> : PUT para a URL emitida em $TMP/<nome-do-pedido>.corpo, com os cabecalhos
# devolvidos; imprime o status do S3. A URL fica num arquivo de configuração do curl (0600).
enviar() {
  local pedido="$1" nome="$2" arquivo="$3" url
  url=$(jq -r '.upload.url' "$TMP/$pedido.corpo")
  {
    printf 'url = "%s"\n' "$url"
    jq -r '.upload.cabecalhos // {} | to_entries[] | "header = \"\(.key): \(.value)\""' "$TMP/$pedido.corpo"
  } > "$TMP/put-$nome.cfg"
  curl --silent --show-error --max-time 60 --request PUT --output "$TMP/$nome.corpo" \
    --write-out '%{http_code}' -K "$TMP/put-$nome.cfg" --upload-file "$arquivo" || true
}

# 5. Sem token: o API Gateway responde 401.
status=$(api i5 - POST /api/videos)
if [[ "$status" == 401 ]]; then pass 5 "POST /api/videos sem token -> 401 (borda)" "HTTP 401"; else fail 5 "POST /api/videos sem token -> 401 (borda)" "obtido $status"; fi

# 6. NLB direto, sem token: 401 do próprio Vídeos (problem+json), e não mais o 200 do echo.
status=$(curl --silent --max-time 20 --output "$TMP/i6.corpo" --dump-header "$TMP/i6.cab" --write-out '%{http_code}' "http://$NLB/api/videos" || true)
if [[ "$status" == 401 ]] && grep -qi '^content-type:.*application/problem+json' "$TMP/i6.cab"; then
  pass 6 "NLB direto sem token -> 401 do Vídeos (problem+json)" "HTTP 401"
else
  fail 6 "NLB direto sem token -> 401 do Vídeos (problem+json)" "obtido $status"
fi

# 7. Solicitar upload: 201, PUT, validade de 15 min e os 3 cabeçalhos assinados.
status=$(solicitar a 01)
VIDEO_A=$(jq -r '.videoId // empty' "$TMP/a.corpo" 2> /dev/null || true)
URL_A=$(jq -r '.upload.url // empty' "$TMP/a.corpo" 2> /dev/null || true)
assinados=$(sed -nE 's/.*[?&]X-Amz-SignedHeaders=([^&]+).*/\1/p' <<< "$URL_A" | sed 's/%3B/;/g')
request_id=$(grep -i '^apigw-requestid:' "$TMP/a.cab" | awk '{print $2}' | tr -d '\r' || true)
correlacao=$(grep -i '^x-correlation-id:' "$TMP/a.cab" | awk '{print $2}' | tr -d '\r' || true)
if [[ "$status" != 201 || -z "$VIDEO_A" ]]; then
  fail 7 "POST /api/videos com o usuário 01 -> 201" "obtido $status"
  echo "Sem vídeo para seguir: abortando." >&2
  exit 1
fi
erros=""
[[ "$(jq -r '.upload.metodo' "$TMP/a.corpo")" == PUT ]] || erros+=" metodo!=PUT"
grep -q 'X-Amz-Expires=900' <<< "$URL_A" || erros+=" X-Amz-Expires!=900"
for h in content-length content-type if-none-match; do
  grep -qw "$h" <<< "$assinados" || erros+=" sem-$h-assinado"
done
[[ "$(jq -r '.status' "$TMP/a.corpo")" == AGUARDANDO_UPLOAD ]] || erros+=" status!=AGUARDANDO_UPLOAD"
if [[ -z "$erros" ]]; then
  pass 7 "POST /api/videos -> 201, PUT, 900 s, assinados: $assinados" "$(url_curta "$URL_A")"
else
  fail 7 "POST /api/videos -> 201, PUT, 900 s, content-length/content-type/if-none-match assinados" "problemas:$erros"
fi
if [[ -n "$request_id" && "$correlacao" == "$request_id" ]]; then
  pass 7b "X-Correlation-Id da resposta = requestId do API Gateway" "$correlacao"
else
  fail 7b "X-Correlation-Id da resposta = requestId do API Gateway" "requestId=${request_id:-ausente} correlation=${correlacao:-ausente}"
fi

# 8. Outro tamanho que o assinado: 403, e o vídeo continua AGUARDANDO_UPLOAD (CA02.7).
status=$(enviar a put-maior "$TMP/video-maior.mp4")
api detalhe-a 01 GET "/api/videos/$VIDEO_A" > /dev/null
if [[ "$status" == 403 && "$(jq -r '.status' "$TMP/detalhe-a.corpo")" == AGUARDANDO_UPLOAD ]]; then
  pass 8 "PUT com $((TAMANHO + 1)) bytes (assinado $TAMANHO) -> 403 e vídeo AGUARDANDO_UPLOAD" "HTTP 403"
else
  fail 8 "PUT com outro tamanho -> 403 e vídeo AGUARDANDO_UPLOAD" "S3 $status; vídeo $(jq -r '.status' "$TMP/detalhe-a.corpo")"
fi

# 9. Upload real: 200 e NA_FILA em até 30 s (CA02.2).
inicio_put=$SECONDS
status=$(enviar a put-a "$TMP/video.mp4")
if [[ "$status" == 200 ]] && esperar_status 01 "$VIDEO_A" NA_FILA; then
  pass 9 "PUT com os cabecalhos -> 200 e GET -> NA_FILA" "$((SECONDS - inicio_put)) s"
else
  fail 9 "PUT com os cabecalhos -> 200 e GET -> NA_FILA em ${PRAZO_STATUS} s" "S3 $status; vídeo $(jq -r '.status' "$TMP/espera.corpo" 2> /dev/null)"
fi

# 10. Reenvio com a mesma URL: 412 (If-None-Match, TM-06).
status=$(enviar a put-a2 "$TMP/video.mp4")
if [[ "$status" == 412 ]]; then pass 10 "2º PUT com a mesma URL -> 412" "HTTP 412"; else fail 10 "2º PUT com a mesma URL -> 412" "obtido $status"; fi

# 11. Evento VideoProntoParaProcessar no tópico do Vídeos.
if evento=$(achar_evento VideoProntoParaProcessar "$VIDEO_A" 1); then
  USUARIO_A=$(jq -r '.payload.usuarioId' <<< "$evento")
  CHAVE_A=$(jq -r '.payload.chaveVideo' <<< "$evento")
  CORR_A=$(jq -r '.correlationId' <<< "$evento")
  MSG_A=$(jq -r '.messageId' <<< "$evento")
  if [[ "$(jq -r '.payload.tamanhoBytes' <<< "$evento")" == "$TAMANHO" && "$CHAVE_A" == "videos/$USUARIO_A/$VIDEO_A/original.mp4" ]]; then
    pass 11 "VideoProntoParaProcessar: tentativa 1, chaveVideo e tamanhoBytes=$TAMANHO" "$CHAVE_A"
  else
    fail 11 "VideoProntoParaProcessar: chaveVideo e tamanhoBytes reais" "$(jq -c '.payload' <<< "$evento")"
  fi
else
  fail 11 "VideoProntoParaProcessar na fila observadora" "não apareceu em ${PRAZO_STATUS} s"
  exit 1
fi

# 12. Sucesso simulado: Iniciado -> PROCESSANDO; zip no S3 + Concluido -> CONCLUIDO; download confere.
publicar_resultado ProcessamentoIniciado "$VIDEO_A" 1 "$CORR_A" "$MSG_A"
iniciado_ok=false
esperar_status 01 "$VIDEO_A" PROCESSANDO && iniciado_ok=true
CHAVE_ZIP="zips/$USUARIO_A/$VIDEO_A/frames.zip"
aws s3 cp "$TMP/frames.zip" "s3://$BUCKET/$CHAVE_ZIP" --only-show-errors
publicar_resultado ProcessamentoConcluido "$VIDEO_A" 1 "$CORR_A" "$MSG_A" \
  ".payload.chaveZip = \"$CHAVE_ZIP\" | .payload.qtdFrames = 2 | .payload.tamanhoZipBytes = $TAMANHO_ZIP"
concluido_ok=false
esperar_status 01 "$VIDEO_A" CONCLUIDO && concluido_ok=true
status=$(api download-a 01 GET "/api/videos/$VIDEO_A/download")
URL_DOWNLOAD=$(jq -r '.url // empty' "$TMP/download-a.corpo" 2> /dev/null || true)
conteudo=""
if [[ "$status" == 200 && -n "$URL_DOWNLOAD" ]]; then
  printf 'url = "%s"\n' "$URL_DOWNLOAD" > "$TMP/get-zip.cfg"
  if curl --silent --show-error --max-time 60 --output "$TMP/baixado.zip" -K "$TMP/get-zip.cfg"; then
    conteudo=$(python3 -I -m zipfile -l "$TMP/baixado.zip" 2> /dev/null | grep -c 'frame-000' || true)
  fi
fi
if $iniciado_ok && $concluido_ok && [[ "$status" == 200 && "$conteudo" == 2 ]] && cmp -s "$TMP/frames.zip" "$TMP/baixado.zip"; then
  pass 12 "Iniciado -> PROCESSANDO; Concluido -> CONCLUIDO; download 200 e o zip confere (2 frames)" "$(url_curta "$URL_DOWNLOAD")"
else
  fail 12 "Iniciado/Concluido -> CONCLUIDO e download 200 com o zip esperado" \
    "PROCESSANDO=$iniciado_ok CONCLUIDO=$concluido_ok download=$status frames=${conteudo:-?}"
fi

# 13. Falha simulada (vídeo B): FALHOU e VideoFalhou sem e-mail, reprocessável.
status=$(solicitar b 01)
VIDEO_B=$(jq -r '.videoId // empty' "$TMP/b.corpo" 2> /dev/null || true)
if [[ "$status" != 201 || -z "$VIDEO_B" ]]; then
  fail 13 "Preparar o vídeo B (POST -> 201)" "obtido $status"
else
  status=$(enviar b put-b "$TMP/video.mp4")
  evento=$(achar_evento VideoProntoParaProcessar "$VIDEO_B" 1 || true)
  if [[ "$status" == 200 && -n "$evento" ]]; then
    CORR_B=$(jq -r '.correlationId' <<< "$evento")
    MSG_B=$(jq -r '.messageId' <<< "$evento")
    publicar_resultado ProcessamentoIniciado "$VIDEO_B" 1 "$CORR_B" "$MSG_B"
    esperar_status 01 "$VIDEO_B" PROCESSANDO || true
    publicar_resultado ProcessamentoFalhou "$VIDEO_B" 1 "$CORR_B" "$MSG_B" \
      '.payload.codigoErro = "VIDEO_INVALIDO" | .payload.permanente = true'
    falhou_ok=false
    esperar_status 01 "$VIDEO_B" FALHOU && falhou_ok=true
    codigo=$(jq -r '.codigoErro // empty' "$TMP/espera.corpo" 2> /dev/null || true)
    falha_evento=$(achar_evento VideoFalhou "$VIDEO_B" 1 || true)
    if $falhou_ok && [[ "$codigo" == VIDEO_INVALIDO && -n "$falha_evento" ]] \
      && jq -e '(.payload | has("email") | not) and .payload.reprocessavel == true' <<< "$falha_evento" > /dev/null \
      && ! grep -qi '@' <<< "$falha_evento"; then
      pass 13 "Falhou (VIDEO_INVALIDO) -> FALHOU; VideoFalhou sem e-mail e reprocessavel=true" "videoId $VIDEO_B"
    else
      fail 13 "Falhou -> FALHOU; VideoFalhou sem e-mail e reprocessavel=true" \
        "FALHOU=$falhou_ok codigo=${codigo:-?} evento=$([[ -n "$falha_evento" ]] && echo ok || echo ausente)"
    fi
  else
    fail 13 "Preparar o vídeo B (PUT -> 200 e evento de upload)" "S3 $status; evento=$([[ -n "$evento" ]] && echo ok || echo ausente)"
  fi
fi

# 14. Reprocessar o vídeo B: 202, NA_FILA, tentativa 2 e novo VideoProntoParaProcessar.
if [[ -n "${VIDEO_B:-}" ]]; then
  status=$(api reproc 01 POST "/api/videos/$VIDEO_B/reprocessar")
  tentativa=$(jq -r '.tentativa // empty' "$TMP/reproc.corpo" 2> /dev/null || true)
  if [[ "$status" == 202 ]] && esperar_status 01 "$VIDEO_B" NA_FILA 10 && achar_evento VideoProntoParaProcessar "$VIDEO_B" 2 > /dev/null; then
    tentativa=$(jq -r '.tentativa' "$TMP/espera.corpo")
    if [[ "$tentativa" == 2 ]]; then
      pass 14 "POST reprocessar -> 202, NA_FILA, tentativa 2 e novo VideoProntoParaProcessar" "HTTP 202"
    else
      fail 14 "POST reprocessar -> tentativa 2" "tentativa $tentativa"
    fi
  else
    fail 14 "POST reprocessar -> 202, NA_FILA, tentativa 2 e novo evento" "obtido $status"
  fi
fi

# 15. Isolamento: o usuário 02 não enxerga o vídeo do 01 (4 x 404, TM-02/TM-03).
inexistente=$(novo_uuid)
s1=$(api i15a 02 GET "/api/videos/$VIDEO_A")
s2=$(api i15b 02 GET "/api/videos/$VIDEO_A/download")
s3=$(api i15c 02 POST "/api/videos/$VIDEO_A/reprocessar")
s4=$(api i15d 02 GET "/api/videos/$inexistente")
if [[ "$s1 $s2 $s3 $s4" == "404 404 404 404" ]]; then
  pass 15 "Usuário 02: detalhe, download, reprocessar do vídeo do 01 e UUID aleatório -> 404 nos 4" "$s1 $s2 $s3 $s4"
else
  fail 15 "Usuário 02: detalhe, download, reprocessar do vídeo do 01 e UUID aleatório -> 404 nos 4" "obtido $s1 $s2 $s3 $s4"
fi

# 16. Bucket privado: GET anônimo do objeto responde 403 (TM-18).
status=$(curl --silent --max-time 20 --output /dev/null --write-out '%{http_code}' \
  "https://$BUCKET.s3.$AWS_DEFAULT_REGION.amazonaws.com/$CHAVE_A" || true)
if [[ "$status" == 403 ]]; then pass 16 "GET anônimo de $CHAVE_A -> 403" "HTTP 403"; else fail 16 "GET anônimo do objeto -> 403" "obtido $status"; fi

# 17. Logs do serviço: JSON com correlationId e videoId; nenhuma URL assinada, token nem e-mail.
if command -v kubectl > /dev/null && kubectl get deploy fiapx-videos -n "$NAMESPACE" > /dev/null 2>&1; then
  kubectl logs -n "$NAMESPACE" -l app=fiapx-videos --tail=-1 --prefix=false --max-log-requests=5 > "$TMP/logs.txt" 2> /dev/null || true
  vazados=$(grep -cE 'X-Amz-Signature|X-Amz-Credential|eyJ[A-Za-z0-9_-]{10,}|[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}' "$TMP/logs.txt" || true)
  com_ids=$(grep -F "$VIDEO_A" "$TMP/logs.txt" | grep -c 'correlationId' || true)
  if [[ "$vazados" == 0 && "$com_ids" -ge 1 ]]; then
    pass 17 "Logs: correlationId e videoId presentes; nenhuma URL assinada, token ou e-mail" "$(wc -l < "$TMP/logs.txt") linhas"
  else
    fail 17 "Logs: correlationId e videoId presentes; nenhuma URL assinada, token ou e-mail" "linhas suspeitas=$vazados linhas do vídeo com correlationId=$com_ids"
  fi
else
  skip 17 "Logs do serviço" "kubectl indisponível ou sem acesso ao deploy fiapx-videos"
fi

# 18. Réplicas: 2 prontas e HPA 2-3.
if command -v kubectl > /dev/null && kubectl get deploy fiapx-videos -n "$NAMESPACE" > /dev/null 2>&1; then
  prontas=$(kubectl get deploy fiapx-videos -n "$NAMESPACE" -o jsonpath='{.status.readyReplicas}')
  hpa=$(kubectl get hpa fiapx-videos-hpa -n "$NAMESPACE" -o jsonpath='{.spec.minReplicas}-{.spec.maxReplicas}' 2> /dev/null || true)
  if [[ "${prontas:-0}" -ge 2 && "$hpa" == "2-3" ]]; then
    pass 18 "2 réplicas prontas e HPA 2-3" "prontas=$prontas hpa=$hpa"
  else
    fail 18 "2 réplicas prontas e HPA 2-3" "prontas=${prontas:-0} hpa=${hpa:-?}"
  fi
else
  skip 18 "Réplicas e HPA" "kubectl indisponível ou sem acesso ao deploy fiapx-videos"
fi

echo
echo "Conta $CONTA; vídeos criados: A=$VIDEO_A B=${VIDEO_B:-n/a} (expiram em 7 dias; o destroy esvazia o bucket)."
if [[ "$FALHAS" -eq 0 ]]; then
  echo "Smoke do Vídeos: tudo OK."
  exit 0
fi
echo "Smoke do Vídeos: $FALHAS falha(s)."
exit 1
