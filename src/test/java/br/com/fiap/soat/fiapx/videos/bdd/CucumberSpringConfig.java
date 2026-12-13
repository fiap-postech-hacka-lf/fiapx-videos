package br.com.fiap.soat.fiapx.videos.bdd;

import br.com.fiap.soat.fiapx.videos.support.IntegracaoTest;
import io.cucumber.spring.CucumberContextConfiguration;
import software.amazon.awssdk.services.s3.S3Client;

/**
 * Liga o Cucumber ao contexto Spring dos ITs. Estende o {@link IntegracaoTest} para o Spring reaproveitar o contexto
 * do cache (um só consumidor de cada fila e uma só outbox no build inteiro) e herdar os containers.
 */
@CucumberContextConfiguration
public class CucumberSpringConfig extends IntegracaoTest {

    static ProcessadorSimulado processadorSimulado() {
        return new ProcessadorSimulado(SNS, UPLOADS.topicoProcessamentoEventos());
    }

    static EventosObservados eventosObservados() {
        return new EventosObservados(() -> receber(UPLOADS.filaObservadora()));
    }

    static S3Client s3() {
        return S3;
    }

    static String bucket() {
        return BUCKET;
    }
}
