package com.symphony.bdk.core.config.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BdkConfigAppV2BotTest {

  private static BdkConfig appConfig(String type) {
    final BdkConfig config = new BdkConfig();
    config.getApp().setType(type);
    config.getApp().setAppId("app-id");
    config.getApp().getPrivateKey().setPath("/path/to/key.pem");
    return config;
  }

  @Test
  void appV2ServiceAccountIsTheBot() {
    final BdkConfig config = appConfig("2.0");
    assertFalse(config.isBotConfigured());

    config.applyAppV2ServiceAccountAsBot();

    assertTrue(config.isBotConfigured());
    assertEquals("app-id", config.getBot().getUsername());
    assertSame(config.getApp().getPrivateKey(), config.getBot().getPrivateKey());
  }

  @Test
  void appV2UsernameOverrideIsUsedAsBotUsername() {
    final BdkConfig config = appConfig("2.0");
    config.getApp().setUsername("service-account");

    config.applyAppV2ServiceAccountAsBot();

    assertEquals("service-account", config.getBot().getUsername());
  }

  @Test
  void explicitBotIsNeverOverridden() {
    final BdkConfig config = appConfig("2.0");
    config.getBot().setUsername("explicit-bot");

    config.applyAppV2ServiceAccountAsBot();

    assertEquals("explicit-bot", config.getBot().getUsername());
  }

  @Test
  void appV1IsUnchanged() {
    final BdkConfig config = appConfig("1.0");

    config.applyAppV2ServiceAccountAsBot();

    assertFalse(config.isBotConfigured());
  }

  @Test
  void unconfiguredAppV2IsUnchanged() {
    final BdkConfig config = new BdkConfig();
    config.getApp().setType("2.0");

    config.applyAppV2ServiceAccountAsBot();

    assertFalse(config.isBotConfigured());
  }
}
