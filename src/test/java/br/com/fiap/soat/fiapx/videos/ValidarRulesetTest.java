package br.com.fiap.soat.fiapx.videos;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ValidarRulesetTest {

  @Test
  void passaDepoisDaCorrecao() {
    assertEquals("videos", "FIAPX-VIDEOS".substring(6).toLowerCase());
  }
}
