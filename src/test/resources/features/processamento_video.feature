# language: pt
# Os 8 cenários da seção 3 da estratégia de testes (fiapx-arquitetura). O Processador é simulado.
Funcionalidade: Processamento de vídeo
  Como usuário do FIAP X
  Quero enviar um vídeo e receber os frames dele num zip
  Para não precisar extraí-los na minha máquina

  @cenario1
  Cenário: Upload e processamento com sucesso
    Quando o usuário A solicita o upload de "aula.mp4" com 1024 bytes
    Então a resposta é 201
    E a URL de upload vale no máximo 15 minutos
    E o vídeo continua em AGUARDANDO_UPLOAD na tentativa 1
    Quando o usuário A envia o arquivo pela URL emitida
    Então o vídeo passa para NA_FILA
    E o evento VideoProntoParaProcessar é publicado na tentativa 1
    Quando o Processador avisa que começou
    Então o vídeo passa para PROCESSANDO
    Quando o Processador avisa que concluiu a tentativa 1
    Então o vídeo passa para CONCLUIDO
    E o usuário A baixa o pacote de frames

  @cenario2
  Esquema do Cenário: Formato e tamanho recusados
    Quando o usuário A solicita o upload de "<arquivo>" com <bytes> bytes
    Então a resposta é <status> com o código <codigo>
    E o usuário A vê 0 vídeos, do mais recente para o mais antigo

    Exemplos:
      | arquivo  | bytes     | status | codigo                |
      | aula.wmv | 1024      | 400    | FORMATO_NAO_SUPORTADO |
      | aula.mp4 | 629145600 | 413    | TAMANHO_EXCEDIDO      |

  @cenario2
  Cenário: Limite de 10 vídeos em andamento
    Dado o usuário A tem 9 vídeos em andamento
    E um vídeo do usuário A que chegou a NA_FILA
    Quando o usuário A solicita o upload de "aula.mp4" com 1024 bytes
    Então a resposta é 409 com o código LIMITE_EM_ANDAMENTO
    Quando o Processador avisa que concluiu a tentativa 1
    Então o vídeo passa para CONCLUIDO
    Quando o usuário A solicita o upload de "aula.mp4" com 1024 bytes
    Então a resposta é 201

  @cenario3
  Cenário: Falha no processamento avisa sem o e-mail do dono
    Dado um vídeo do usuário A que chegou a PROCESSANDO
    Quando o Processador avisa que falhou com VIDEO_INVALIDO
    Então o vídeo falhou com o código VIDEO_INVALIDO
    E o evento VideoFalhou é publicado com VIDEO_INVALIDO e sem e-mail

  @cenario4
  Esquema do Cenário: Reprocessar
    Dado um vídeo do usuário A que chegou a <partida>
    Quando passam <horas> horas
    E o usuário A pede o reprocessamento
    Então a resposta é <resposta>
    E o vídeo continua em <status> na tentativa <tentativa>

    Exemplos: aceito
      | partida        | horas | resposta | status  | tentativa |
      | VIDEO_INVALIDO | 0     | 202      | NA_FILA | 2         |

    Exemplos: recusado, sem mudar nada
      | partida          | horas | resposta | status    | tentativa |
      | CONCLUIDO        | 0     | 409      | CONCLUIDO | 1         |
      | DURACAO_EXCEDIDA | 0     | 409      | FALHOU    | 1         |
      # Restam menos de 3 h dos 7 dias em que o original fica guardado
      | VIDEO_INVALIDO   | 166   | 410      | FALHOU    | 1         |

  @cenario5
  Cenário: Resultado atrasado da tentativa anterior é ignorado
    Dado um vídeo do usuário A que chegou a VIDEO_INVALIDO
    Quando o usuário A pede o reprocessamento
    Então a resposta é 202
    E o evento VideoProntoParaProcessar é publicado na tentativa 2
    Quando o Processador avisa que concluiu a tentativa 1
    Então o resultado da tentativa antiga é ignorado
    E o vídeo continua em NA_FILA na tentativa 2

  @cenario6
  Cenário: Cada usuário só enxerga os próprios vídeos
    Dado o usuário B tem 2 vídeos em andamento
    E o usuário A tem 2 vídeos em andamento
    E um vídeo do usuário A que chegou a VIDEO_INVALIDO
    Então o usuário A vê 3 vídeos, do mais recente para o mais antigo
    E o usuário B vê 2 vídeos, do mais recente para o mais antigo
    Quando o usuário B pede o detalhe do vídeo
    Então a resposta é 404 com o código VIDEO_NAO_ENCONTRADO
    Quando o usuário B pede o download
    Então a resposta é 404 com o código VIDEO_NAO_ENCONTRADO
    Quando o usuário B pede o reprocessamento
    Então a resposta é 404 com o código VIDEO_NAO_ENCONTRADO
    E o vídeo continua em FALHOU na tentativa 1

  @cenario7
  Esquema do Cenário: Tempo esgotado no processamento
    Dado um vídeo do usuário A que chegou a <partida>
    Quando passam <horas> horas
    E a reconciliação roda
    Então o vídeo falhou com o código TEMPO_ESGOTADO
    E o evento VideoFalhou é publicado com TEMPO_ESGOTADO e sem e-mail

    Exemplos:
      | partida     | horas |
      | NA_FILA     | 2     |
      | PROCESSANDO | 1     |

  @cenario7
  Cenário: Upload que não chega expira sem aviso
    Dado um vídeo do usuário A que chegou a AGUARDANDO_UPLOAD
    Quando passam 1 horas
    E a reconciliação roda
    Então o vídeo passa para EXPIRADO
    E nenhum evento VideoFalhou é publicado

  @cenario8
  Cenário: Download antes de concluir e depois da retenção
    Dado um vídeo do usuário A que chegou a PROCESSANDO
    Quando o usuário A pede o download
    Então a resposta é 409 com o código ESTADO_INVALIDO
    Quando o Processador avisa que concluiu a tentativa 1
    Então o vídeo passa para CONCLUIDO
    Quando passam 168 horas
    E o usuário A pede o download
    Então a resposta é 410 com o código ARQUIVO_EXPIRADO
    E o vídeo continua em CONCLUIDO na tentativa 1
