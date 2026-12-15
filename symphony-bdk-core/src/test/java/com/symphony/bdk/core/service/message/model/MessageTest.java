package com.symphony.bdk.core.service.message.model;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.symphony.bdk.core.service.message.exception.MessageCreationException;

import com.symphony.bdk.template.api.Template;
import com.symphony.bdk.template.api.TemplateEngine;

import org.junit.jupiter.api.Test;

import java.util.Map;

class MessageTest {

  @Test
  void cannotCreateMessageWithNoContent() {
    assertThrows(MessageCreationException.class, Message.builder()::build);
  }

  @Test
  void checkDefaultVersion() {
    assertEquals("2.0", Message.builder().content("foobar").build().getVersion());
  }

  @Test
  void checkMessageMLAppendedToContentIfNotSet() {
    assertEquals("<messageML>hello</messageML>", Message.builder().content("hello").build().getContent());
  }

  @Test
  void checkMessageMLNotAppendedToContentIfSet() {
    assertEquals("<messageML>hello</messageML>", Message.builder().content("<messageML>hello</messageML>").build().getContent());
  }

  @Test
  void checkMessageMLNotAppendedToContentIfSetWithSpaces() {
    assertEquals("<messageML>hello</messageML>", Message.builder().content(" <messageML>hello</messageML> ").build().getContent());
  }

  @Test
  void checkMessageMLWithoutClosingTagIsLeftUnchanged() {
    assertEquals("<messageML>hello", Message.builder().content("<messageML>hello").build().getContent());
  }

  @Test
  void checkMessageMLWithoutOpeningTagIsLeftUnchanged() {
    assertEquals("hello</messageML>", Message.builder().content("hello</messageML>").build().getContent());
  }

  // https://github.com/finos/symphony-bdk-java/issues/924
  private static final String ISSUE_924_TEMPLATE =
      "<#setting time_zone=\"UTC\">\n"
      + "<#assign sendMentionToAll = false>\n"
      + "<#assign displayDashboard = false>\n"
      + "<#assign dashboardLink = \"\">\n"
      + "<#assign SPLUNK_BASE_URL = \"https://symphony.splunkcloud.com/en-US/app/search/search?q=\">\n"
      + "<messageML>\n"
      + "<h5><b>${entity['groupLabels'].alertname}</b></h5>\n"
      + "</messageML>";

  @Test
  void issue924_templateWithFreemarkerDirectivesBeforeMessageMLRenderedByEngineShouldBuild() {
    final Map<String, Object> params = Map.of("entity", Map.of("groupLabels", Map.of("alertname", "disk-full")));
    final Template template = TemplateEngine.getDefaultImplementation().newTemplateFromString(ISSUE_924_TEMPLATE);

    final Message message = Message.builder().template(template, params).build();

    assertTrue(message.getContent().contains("<h5><b>disk-full</b></h5>"));
  }

  @Test
  void issue924_contentWithPreambleBeforeMessageMLShouldNotThrow() {
    final Message message = Message.builder().content(ISSUE_924_TEMPLATE).build();

    assertEquals(ISSUE_924_TEMPLATE, message.getContent());
  }

  @Test
  void checkMessageSilentValueIfSet() {
    assertEquals(Boolean.FALSE, Message.builder().content("<messageML>hello</messageML>").silent(Boolean.FALSE).build().getSilent());
  }

  @Test
  void checkMessageSilentDefaultValue() {
    assertEquals(Boolean.TRUE, Message.builder().content("<messageML>hello</messageML>").build().getSilent());
  }

  @Test
  void checkBetaModeNotAddedByDefault() {
    Message message = Message.builder().content("hello").build();
    assertEquals("<messageML>hello</messageML>", message.getContent());
    assertNull(message.getBeta());
  }

  @Test
  void checkBetaModeAddedWhenTrue() {
    Message message = Message.builder().content("hello").beta(true).build();
    assertEquals("<messageML beta=\"true\">hello</messageML>", message.getContent());
    assertEquals(Boolean.TRUE, message.getBeta());
  }

  @Test
  void checkBetaModeNotAddedWhenFalse() {
    Message message = Message.builder().content("hello").beta(false).build();
    assertEquals("<messageML>hello</messageML>", message.getContent());
    assertEquals(Boolean.FALSE, message.getBeta());
  }

  @Test
  void checkBetaTrueWithPreWrappedContentThrowsException() {
    MessageCreationException exception = assertThrows(
        MessageCreationException.class,
        () -> Message.builder().content("<messageML>hello</messageML>").beta(true).build()
    );
    assertTrue(exception.getMessage().contains("Cannot set beta=true when content is already wrapped"));
  }

  @Test
  void checkBetaTrueWithPreWrappedBetaContentAllowed() {
    Message message = Message.builder()
        .content("<messageML beta=\"true\">hello</messageML>")
        .beta(true)
        .build();
    assertEquals("<messageML beta=\"true\">hello</messageML>", message.getContent());
  }
}
