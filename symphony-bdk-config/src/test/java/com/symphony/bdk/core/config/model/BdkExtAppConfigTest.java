package com.symphony.bdk.core.config.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.symphony.bdk.core.config.BdkConfigLoader;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;

class BdkExtAppConfigTest {

  private ListAppender<ILoggingEvent> appender;
  private Logger logger;

  @BeforeEach
  void setUp() {
    this.logger = (Logger) LoggerFactory.getLogger(BdkExtAppConfig.class);
    this.appender = new ListAppender<>();
    this.appender.start();
    this.logger.addAppender(this.appender);
  }

  @AfterEach
  void tearDown() {
    this.logger.detachAppender(this.appender);
  }

  @Test
  void testDefaultType() {
    final BdkExtAppConfig config = new BdkExtAppConfig();

    assertThat(config.getType()).isEqualTo("1.0");
    assertThat(config.isAppV2()).isFalse();
    assertThat(warnings()).isZero();
  }

  @Test
  void testTypeV1() {
    final BdkExtAppConfig config = new BdkExtAppConfig();
    config.setType("1.0");

    assertThat(config.isAppV2()).isFalse();
    assertThat(warnings()).isZero();
  }

  @Test
  void testTypeV2() {
    final BdkExtAppConfig config = new BdkExtAppConfig();
    config.setType("2.0");

    assertThat(config.isAppV2()).isTrue();
    assertThat(warnings()).isZero();
  }

  @Test
  void testUnrecognizedTypeFallsBackToV1() {
    final BdkExtAppConfig config = new BdkExtAppConfig();
    config.setType("3.0");

    assertThat(config.isAppV2()).isFalse();
    assertThat(warnings()).isEqualTo(1);

    // behaves as 1.0: appId alone is not enough
    config.setAppId("appId");
    assertThat(config.isConfigured()).isFalse();
  }

  @Test
  void testAppV2NotConfiguredWithAppIdOnly() {
    final BdkExtAppConfig config = new BdkExtAppConfig();
    config.setType("2.0");
    config.setAppId("appId");

    assertThat(config.isConfigured()).isFalse();
  }

  @Test
  void testAppV2ConfiguredWithAppIdAndPrivateKey() {
    final BdkExtAppConfig config = new BdkExtAppConfig();
    config.setType("2.0");
    config.setAppId("appId");
    config.getPrivateKey().setPath("/path/to/key.pem");

    assertThat(config.isConfigured()).isTrue();

    final BdkConfig bdkConfig = new BdkConfig();
    bdkConfig.setApp(config);
    assertThat(bdkConfig.isOboConfigured()).isTrue();
  }

  @Test
  void testAppV2NotConfiguredWithoutAppId() {
    final BdkExtAppConfig config = new BdkExtAppConfig();
    config.setType("2.0");
    config.getPrivateKey().setPath("/path/to/key.pem");

    assertThat(config.isConfigured()).isFalse();

    config.setAppId("");
    assertThat(config.isConfigured()).isFalse();
  }

  @Test
  void testAppV1NotConfiguredWithAppIdOnly() {
    final BdkExtAppConfig config = new BdkExtAppConfig();
    config.setAppId("appId");

    assertThat(config.isConfigured()).isFalse();
  }

  @Test
  void testServiceAccountUsernameDefaultsToAppId() {
    final BdkExtAppConfig config = new BdkExtAppConfig();
    config.setAppId("appId");

    assertThat(config.getUsername()).isNull();
    assertThat(config.getServiceAccountUsername()).isEqualTo("appId");

    config.setUsername(" ");
    assertThat(config.getServiceAccountUsername()).isEqualTo("appId");
  }

  @Test
  void testServiceAccountUsernameOverride() {
    final BdkExtAppConfig config = new BdkExtAppConfig();
    config.setAppId("appId");
    config.setUsername("app-service-account");

    assertThat(config.getServiceAccountUsername()).isEqualTo("app-service-account");
  }

  @Test
  void testLoadAppV2FromYaml() throws Exception {
    final BdkConfig config = BdkConfigLoader.loadFromClasspath("/config/config_app_v2.yaml");

    assertThat(config.getApp().getAppId()).isEqualTo("app-id");
    assertThat(config.getApp().getType()).isEqualTo("2.0");
    assertThat(config.getApp().isAppV2()).isTrue();
    assertThat(config.getApp().getServiceAccountUsername()).isEqualTo("app-id");
    assertThat(config.isOboConfigured()).isTrue();
    assertThat(config.isBotConfigured()).isFalse();
  }

  private long warnings() {
    return this.appender.list.stream().filter(e -> e.getLevel() == Level.WARN).count();
  }
}
