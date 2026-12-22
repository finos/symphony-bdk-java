package com.symphony.bdk.core.service.message;

import static com.symphony.bdk.core.util.IdUtil.fromUrlSafeId;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.retry.RetryWithRecoveryBuilder;
import com.symphony.bdk.core.service.message.exception.MessageCreationException;
import com.symphony.bdk.core.service.message.model.Message;
import com.symphony.bdk.core.service.pagination.model.PaginationAttribute;
import com.symphony.bdk.core.service.stream.constant.AttachmentSort;
import com.symphony.bdk.core.test.BdkMockServer;
import com.symphony.bdk.core.test.BdkMockServerExtension;
import com.symphony.bdk.core.test.JsonHelper;
import com.symphony.bdk.core.test.MockApiClient;
import com.symphony.bdk.gen.api.AttachmentsApi;
import com.symphony.bdk.gen.api.DefaultApi;
import com.symphony.bdk.gen.api.MessageApi;
import com.symphony.bdk.gen.api.MessageSuppressionApi;
import com.symphony.bdk.gen.api.MessagesApi;
import com.symphony.bdk.gen.api.PodApi;
import com.symphony.bdk.gen.api.StreamsApi;
import com.symphony.bdk.gen.api.model.MessageMetadataResponse;
import com.symphony.bdk.gen.api.model.MessageMetadataResponseParent;
import com.symphony.bdk.gen.api.model.MessageReceiptDetailResponse;
import com.symphony.bdk.gen.api.model.MessageSearchQuery;
import com.symphony.bdk.gen.api.model.MessageStatus;
import com.symphony.bdk.gen.api.model.MessageSuppressionResponse;
import com.symphony.bdk.gen.api.model.SemanticSearchQuery;
import com.symphony.bdk.gen.api.model.V4ConversationBlocks;
import com.symphony.bdk.gen.api.model.StreamAttachmentItem;
import com.symphony.bdk.gen.api.model.V4ImportResponse;
import com.symphony.bdk.gen.api.model.V4Message;
import com.symphony.bdk.gen.api.model.V4MessageBlastResponse;
import com.symphony.bdk.gen.api.model.V4Stream;
import com.symphony.bdk.http.api.ApiClient;
import com.symphony.bdk.http.api.ApiClientBodyPart;
import com.symphony.bdk.http.api.ApiException;
import com.symphony.bdk.http.api.ApiRuntimeException;
import com.symphony.bdk.template.api.TemplateEngine;

import org.apache.commons.io.IOUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;

import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CancellationException;
import java.util.stream.Collectors;
import java.util.stream.Stream;

class MessageServiceTest {

  private static final String V4_STREAM_MESSAGE = "/agent/v4/stream/{sid}/message";
  private static final String V4_SEARCH_MESSAGES = "/agent/v1/message/search";
  private static final String V4_SEARCH_MESSAGES_SEMANTIC = "/agent/v4/message/search/semantic";
  private static final String V4_SEARCH_MESSAGES_SEMANTIC_CONTEXT = "/agent/v4/message/search/semantic/context";
  private static final String V4_SEARCH_MESSAGES_SEMANTIC_CONTEXT_MARKDOWN =
      "/agent/v4/message/search/semantic/context/markdown";
  private static final String V4_STREAM_MESSAGE_CREATE = "/agent/v4/stream/{sid}/message/create";
  private static final String V4_STREAM_MESSAGE_UPDATE = "/agent/v4/stream/{sid}/message/{mid}/update";
  private static final String V4_MESSAGE_IMPORT = "/agent/v4/message/import";
  private static final String V4_BLAST_MESSAGE = "/agent/v4/message/blast";
  private static final String V1_MESSAGE_SUPPRESSION = "/pod/v1/admin/messagesuppression/{id}/suppress";
  private static final String V1_MESSAGE_STATUS = "/pod/v1/message/{mid}/status";
  private static final String V1_ALLOWED_TYPES = "/pod/v1/files/allowedTypes";
  private static final String V1_STREAM_ATTACHMENTS = "/pod/v1/streams/{sid}/attachments";
  private static final String V1_MESSAGE_GET = "/agent/v1/message/{id}";
  private static final String V1_MESSAGE_RECEIPTS = "/pod/v1/admin/messages/{messageId}/receipts";
  private static final String V1_MESSAGE_RELATIONSHIPS = "/pod/v1/admin/messages/{messageId}/metadata/relationships";

  private static final String STREAM_ID = "streamId";
  private static final String MESSAGE_ID = "messageId";
  private static final String MESSAGE = "<messageML>message</messageML>";
  private static final String TOKEN = "1234";

  private MockApiClient mockApiClient;
  private ApiClient agentClient;
  private MessageService messageService;
  private StreamsApi streamsApi;
  private AttachmentsApi attachmentsApi;
  private TemplateEngine templateEngine;
  private AuthSession authSession;
  private MessagesApi messagesApi;
  private MessageApi messageApi;
  private MessageSuppressionApi messageSuppressionApi;
  private PodApi podApi;
  private DefaultApi defaultApi;

  @BeforeEach
  void setUp() {
    authSession = mock(AuthSession.class);
    when(authSession.getSessionToken()).thenReturn(TOKEN);
    when(authSession.getKeyManagerToken()).thenReturn(TOKEN);

    mockApiClient = new MockApiClient();
    ApiClient podClient = mockApiClient.getApiClient("/pod");
    agentClient = spy(mockApiClient.getApiClient("/agent"));

    templateEngine = mock(TemplateEngine.class);
    streamsApi = spy(new StreamsApi(podClient));
    attachmentsApi = spy(new AttachmentsApi(agentClient));
    messagesApi = new MessagesApi(agentClient);
    messageApi = new MessageApi(podClient);
    messageSuppressionApi = new MessageSuppressionApi(podClient);
    podApi = new PodApi(podClient);
    defaultApi = new DefaultApi(podClient);

    messageService = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi, podApi,
        attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>());
  }

  @Test
  void nonOboEndpointShouldThrowExceptionInOboMode() {
    messageService = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi, podApi,
        attachmentsApi, defaultApi, templateEngine, new RetryWithRecoveryBuilder<>());

    assertThrows(IllegalStateException.class, () -> messageService.getMessage("message.id"));
  }

  @Test
  void testSendMessageObo() throws IOException {
    mockApiClient.onPost(V4_STREAM_MESSAGE_CREATE.replace("{sid}", STREAM_ID),
        JsonHelper.readFromClasspath("/message/send_message.json"));

    messageService = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi, podApi,
        attachmentsApi, defaultApi, templateEngine, new RetryWithRecoveryBuilder<>());
    final V4Message sentMessage = messageService.obo(authSession).send(STREAM_ID, MESSAGE);

    assertEquals(MESSAGE_ID, sentMessage.getMessageId());
  }

  @Test
  void testSendBlastObo() throws IOException {
    mockApiClient.onPost(V4_BLAST_MESSAGE, JsonHelper.readFromClasspath("/message/blast_message.json"));

    messageService = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi, podApi,
        attachmentsApi, defaultApi, templateEngine, new RetryWithRecoveryBuilder<>());
    final V4MessageBlastResponse blastResponse = messageService.obo(authSession)
        .send(Arrays.asList("sid1", "sid2"), Message.builder().content(MESSAGE).build());

    assertNotNull(blastResponse);
    assertEquals(2, blastResponse.getMessages().size());
  }

  @Test
  void testGetMessagesWithStreamObject() {
    MessageService service = spy(messageService);
    doReturn(Collections.emptyList()).when(service).listMessages(anyString(), any(Instant.class), any(Instant.class));

    final V4Stream v4Stream = new V4Stream().streamId(STREAM_ID);
    Instant now = Instant.now();
    assertNotNull(service.listMessages(v4Stream, now, now.plus(10, ChronoUnit.SECONDS)));
    verify(service).listMessages(STREAM_ID, now, now.plus(10, ChronoUnit.SECONDS));
  }

  @Test
  void testGetPaginationMessagesWithStreamObject() {
    MessageService service = spy(messageService);
    doReturn(Collections.emptyList()).when(service).listMessages(anyString(), any(Instant.class), any(PaginationAttribute.class));

    final V4Stream v4Stream = new V4Stream().streamId(STREAM_ID);
    Instant now = Instant.now();
    PaginationAttribute pagination = new PaginationAttribute(2, 2);
    assertNotNull(service.listMessages(v4Stream, now, pagination));
    verify(service).listMessages(STREAM_ID, now, pagination);
  }

  @Test
  void testGetPaginationMessagesWithStreamObjectUntil() {
    MessageService service = spy(messageService);
    doReturn(Collections.emptyList()).when(service).listMessages(anyString(), any(Instant.class), any(Instant.class), any(PaginationAttribute.class));

    final V4Stream v4Stream = new V4Stream().streamId(STREAM_ID);
    Instant now = Instant.now();
    PaginationAttribute pagination = new PaginationAttribute(2, 2);
    assertNotNull(service.listMessages(v4Stream, now, now.plus(10, ChronoUnit.SECONDS), pagination));
    verify(service).listMessages(STREAM_ID, now, now.plus(10, ChronoUnit.SECONDS), pagination);
  }

  @Test
  void testGetMessagesUntil() throws IOException {
    final String streamId = "streamid";
    mockApiClient.onGet(V4_STREAM_MESSAGE.replace("{sid}", streamId),
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));

    final List<V4Message> messages = messageService.listMessages(streamId, Instant.now(), Instant.now());

    assertEquals(2, messages.size());
    assertEquals(Arrays.asList("messageId1", "messageId2"),
        messages.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
  }

  @Test
  void testGetMessagesWithStreamObjectUntil() {
    MessageService service = spy(messageService);
    doReturn(Collections.emptyList()).when(service).listMessages(anyString(), any(Instant.class));

    final V4Stream v4Stream = new V4Stream().streamId(STREAM_ID);
    Instant now = Instant.now();
    assertNotNull(service.listMessages(v4Stream, now));
    verify(service).listMessages(STREAM_ID, now);
  }

  @Test
  void testGetMessages() throws IOException {
    final String streamId = "streamid";
    mockApiClient.onGet(V4_STREAM_MESSAGE.replace("{sid}", streamId),
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));

    final List<V4Message> messages = messageService.listMessages(streamId, Instant.now());

    assertEquals(2, messages.size());
    assertEquals(Arrays.asList("messageId1", "messageId2"),
        messages.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
  }

  @Test
  void testSearchMessages() throws IOException {
    mockApiClient.onPost(V4_SEARCH_MESSAGES,
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));

    final List<V4Message> messages = messageService.searchMessages(new MessageSearchQuery());

    assertEquals(2, messages.size());
    assertEquals(Arrays.asList("messageId1", "messageId2"),
        messages.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
  }

  @Test
  void testSearchMessagesQueryValidation() {
    final MessageSearchQuery query = new MessageSearchQuery().streamType("FOO");
    assertThrows(
        IllegalArgumentException.class,
        () -> messageService.searchMessages(query),
        "checks if streamType value is a valid one"
    );

    final MessageSearchQuery query2 = new MessageSearchQuery().text("foo");
    assertThrows(
        IllegalArgumentException.class,
        () -> messageService.searchMessages(query2),
        "text require streamId arg to be provided"
    );
  }

  @Test
  void testSearchMessagesSemantic() throws IOException {
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC,
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));

    final List<V4Message> messages = messageService.searchMessagesSemantic("find the budget discussion");

    assertEquals(2, messages.size());
    assertEquals(Arrays.asList("messageId1", "messageId2"),
        messages.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
  }

  @Test
  void testSearchMessagesSemanticWithAllParameters() throws IOException {
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC,
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));

    final List<V4Message> messages = messageService.searchMessagesSemantic("query", STREAM_ID,
        new PaginationAttribute(0, 10));

    assertEquals(2, messages.size());
    assertEquals(Arrays.asList("messageId1", "messageId2"),
        messages.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
  }

  @Test
  void testSearchMessagesSemanticWithDateRange() throws Exception {
    MessagesApi spiedMessagesApi = spy(new MessagesApi(mockApiClient.getApiClient("/agent")));
    MessageService service = new MessageService(spiedMessagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>());
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC,
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));
    final Instant from = Instant.parse("2026-07-23T00:00:00Z");
    final Instant to = Instant.parse("2026-07-26T00:00:00Z");

    final List<V4Message> messages = service.searchMessagesSemantic("query", null, from, to, null);

    assertEquals(2, messages.size());
    ArgumentCaptor<SemanticSearchQuery> queryCaptor = ArgumentCaptor.forClass(SemanticSearchQuery.class);
    verify(spiedMessagesApi).v4MessageSearchSemanticPost(isNull(), isNull(), eq(TOKEN), eq(TOKEN),
        queryCaptor.capture());
    assertEquals("query", queryCaptor.getValue().getText());
    assertEquals(1784764800000L, queryCaptor.getValue().getFromDate());
    assertEquals(1785024000000L, queryCaptor.getValue().getToDate());
  }

  @Test
  void testSearchMessagesSemanticWithOpenEndedDateRange() throws Exception {
    MessagesApi spiedMessagesApi = spy(new MessagesApi(mockApiClient.getApiClient("/agent")));
    MessageService service = new MessageService(spiedMessagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>());
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC,
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));
    final Instant from = Instant.parse("2026-07-23T00:00:00Z");

    service.searchMessagesSemantic("query", STREAM_ID, from, null, new PaginationAttribute(0, 10));

    ArgumentCaptor<SemanticSearchQuery> queryCaptor = ArgumentCaptor.forClass(SemanticSearchQuery.class);
    verify(spiedMessagesApi).v4MessageSearchSemanticPost(eq(0), eq(10), eq(TOKEN), eq(TOKEN),
        queryCaptor.capture());
    assertEquals(1784764800000L, queryCaptor.getValue().getFromDate());
    assertNull(queryCaptor.getValue().getToDate());
  }

  @Test
  void testSearchMessagesSemanticWithoutDateRangeSendsNoDates() throws Exception {
    MessagesApi spiedMessagesApi = spy(new MessagesApi(mockApiClient.getApiClient("/agent")));
    MessageService service = new MessageService(spiedMessagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>());
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC,
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));

    service.searchMessagesSemantic("query", STREAM_ID, null);

    ArgumentCaptor<SemanticSearchQuery> queryCaptor = ArgumentCaptor.forClass(SemanticSearchQuery.class);
    verify(spiedMessagesApi).v4MessageSearchSemanticPost(isNull(), isNull(), eq(TOKEN), eq(TOKEN),
        queryCaptor.capture());
    assertNull(queryCaptor.getValue().getFromDate());
    assertNull(queryCaptor.getValue().getToDate());
  }

  @Test
  void testSearchMessagesSemanticWithInvalidDateRangeThrows() {
    final Instant date = Instant.parse("2026-07-23T00:00:00Z");

    assertThrows(IllegalArgumentException.class,
        () -> messageService.searchMessagesSemantic("query", null, date, date, null));
    assertThrows(IllegalArgumentException.class,
        () -> messageService.searchMessagesSemantic("query", null, date.plusSeconds(1), date, null));
  }

  @Test
  void testSearchMessagesSemanticWithStreamDelegatesWithoutDateRange() {
    MessageService service = spy(messageService);
    doReturn(Collections.emptyList()).when(service)
        .searchMessagesSemantic(anyString(), anyString(), isNull(), isNull(), isNull());

    assertNotNull(service.searchMessagesSemantic("query", STREAM_ID, null));
    verify(service).searchMessagesSemantic("query", STREAM_ID, null, null, null);
  }

  @Test
  void testSearchMessagesSemanticWithRoomFilters() throws Exception {
    MessagesApi spiedMessagesApi = spy(new MessagesApi(mockApiClient.getApiClient("/agent")));
    MessageService service = new MessageService(spiedMessagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>());
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC,
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));
    final SemanticSearchQuery query = new SemanticSearchQuery().text("query")
        .channels(List.of(SemanticSearchQuery.ChannelsEnum.WECHAT, SemanticSearchQuery.ChannelsEnum.PHONE))
        .audience(SemanticSearchQuery.AudienceEnum.EXTERNAL);

    final List<V4Message> messages = service.searchMessagesSemantic(query, new PaginationAttribute(0, 10));

    assertEquals(2, messages.size());
    ArgumentCaptor<SemanticSearchQuery> queryCaptor = ArgumentCaptor.forClass(SemanticSearchQuery.class);
    verify(spiedMessagesApi).v4MessageSearchSemanticPost(eq(0), eq(10), eq(TOKEN), eq(TOKEN),
        queryCaptor.capture());
    assertEquals("query", queryCaptor.getValue().getText());
    assertEquals(List.of(SemanticSearchQuery.ChannelsEnum.WECHAT, SemanticSearchQuery.ChannelsEnum.PHONE),
        queryCaptor.getValue().getChannels());
    assertEquals(SemanticSearchQuery.AudienceEnum.EXTERNAL, queryCaptor.getValue().getAudience());
  }

  @Test
  void testSearchConversationBlocks() throws Exception {
    MessagesApi spiedMessagesApi = spy(new MessagesApi(mockApiClient.getApiClient("/agent")));
    MessageService service = new MessageService(spiedMessagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>());
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC_CONTEXT,
        JsonHelper.readFromClasspath("/message/semantic_conversation_blocks.json"));
    final SemanticSearchQuery query = new SemanticSearchQuery().text("query").threadId(STREAM_ID)
        .audience(SemanticSearchQuery.AudienceEnum.INTERNAL);

    final V4ConversationBlocks blocks = service.searchConversationBlocks(query, new PaginationAttribute(0, 10));

    assertEquals(3L, blocks.getTotal());
    assertEquals(1, blocks.getResults().size());
    assertEquals("streamid", blocks.getResults().get(0).getStreamId());
    assertEquals(Arrays.asList("messageId1", "messageId2"),
        blocks.getResults().get(0).getMessages().stream().map(V4Message::getMessageId).collect(Collectors.toList()));
    ArgumentCaptor<SemanticSearchQuery> queryCaptor = ArgumentCaptor.forClass(SemanticSearchQuery.class);
    verify(spiedMessagesApi).v4MessageSearchSemanticContextPost(eq(0), eq(10), eq(TOKEN), eq(TOKEN),
        queryCaptor.capture());
    assertEquals("query", queryCaptor.getValue().getText());
    assertEquals(SemanticSearchQuery.AudienceEnum.INTERNAL, queryCaptor.getValue().getAudience());
  }

  @Test
  void testSearchConversationBlocksWithInvalidDateRangeThrows() {
    final SemanticSearchQuery query = new SemanticSearchQuery().text("query").fromDate(2L).toDate(1L);
    assertThrows(IllegalArgumentException.class, () -> messageService.searchConversationBlocks(query, null));
  }

  @Test
  void shouldDelegateSearchConversationBlocksToOverrideWhenRegistered() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    final SemanticSearchQuery query = new SemanticSearchQuery().text("query");
    final V4ConversationBlocks expected = new V4ConversationBlocks().total(0L);
    when(override.searchConversationBlocks(eq(authSession), eq(query), isNull())).thenReturn(expected);
    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    assertEquals(expected, serviceWithOverride.searchConversationBlocks(query, null));
  }

  @Test
  void testSearchConversationBlocksMarkdown() throws Exception {
    MessagesApi spiedMessagesApi = spy(new MessagesApi(mockApiClient.getApiClient("/agent")));
    MessageService service = new MessageService(spiedMessagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>());
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC_CONTEXT_MARKDOWN, "\"# Semantic Search Results\"");
    final SemanticSearchQuery query = new SemanticSearchQuery().text("query").threadId(STREAM_ID)
        .audience(SemanticSearchQuery.AudienceEnum.INTERNAL);

    final String markdown = service.searchConversationBlocksMarkdown(query, new PaginationAttribute(0, 10));

    assertEquals("# Semantic Search Results", markdown);
    ArgumentCaptor<SemanticSearchQuery> queryCaptor = ArgumentCaptor.forClass(SemanticSearchQuery.class);
    verify(spiedMessagesApi).v4MessageSearchSemanticContextMarkdownPost(eq(0), eq(10), eq(TOKEN), eq(TOKEN),
        queryCaptor.capture());
    assertEquals("query", queryCaptor.getValue().getText());
    assertEquals(SemanticSearchQuery.AudienceEnum.INTERNAL, queryCaptor.getValue().getAudience());
  }

  @Test
  void testSearchConversationBlocksMarkdownFailed() {
    mockApiClient.onPost(403, V4_SEARCH_MESSAGES_SEMANTIC_CONTEXT_MARKDOWN, "{}");
    final SemanticSearchQuery query = new SemanticSearchQuery().text("query");

    assertThrows(ApiRuntimeException.class, () -> messageService.searchConversationBlocksMarkdown(query, null));
  }

  @Test
  void testSearchConversationBlocksMarkdownWithInvalidDateRangeThrows() {
    final SemanticSearchQuery query = new SemanticSearchQuery().text("query").fromDate(2L).toDate(1L);
    assertThrows(IllegalArgumentException.class, () -> messageService.searchConversationBlocksMarkdown(query, null));
  }

  @Test
  void shouldDelegateSearchConversationBlocksMarkdownToOverrideWhenRegistered() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    final SemanticSearchQuery query = new SemanticSearchQuery().text("query");
    when(override.searchConversationBlocksMarkdown(eq(authSession), eq(query), isNull())).thenReturn("# Results");
    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    assertEquals("# Results", serviceWithOverride.searchConversationBlocksMarkdown(query, null));
  }

  @Test
  void testSearchMessagesSemanticSimpleDelegates() {
    MessageService service = spy(messageService);
    doReturn(Collections.emptyList()).when(service)
        .searchMessagesSemantic(anyString(), isNull(), isNull());

    assertNotNull(service.searchMessagesSemantic("query"));
    verify(service).searchMessagesSemantic("query", null, null);
  }

  @Test
  void testSearchMessagesSemanticWithPaginationDelegates() {
    MessageService service = spy(messageService);
    doReturn(Collections.emptyList()).when(service)
        .searchMessagesSemantic(anyString(), isNull(), any(PaginationAttribute.class));

    final PaginationAttribute pagination = new PaginationAttribute(2, 2);
    assertNotNull(service.searchMessagesSemantic("query", pagination));
    verify(service).searchMessagesSemantic("query", null, pagination);
  }

  @Test
  void testSearchMessagesSemanticWithDateRangeDelegatesToQuery() {
    MessageService service = spy(messageService);
    doReturn(Collections.emptyList()).when(service)
        .searchMessagesSemantic(any(SemanticSearchQuery.class), any(PaginationAttribute.class));
    final Instant from = Instant.parse("2026-07-23T00:00:00Z");
    final Instant to = Instant.parse("2026-07-26T00:00:00Z");

    final PaginationAttribute pagination = new PaginationAttribute(2, 2);
    assertNotNull(service.searchMessagesSemantic("query", STREAM_ID, from, to, pagination));
    verify(service).searchMessagesSemantic(new SemanticSearchQuery()
        .text("query")
        .threadId(STREAM_ID)
        .fromDate(from.toEpochMilli())
        .toDate(to.toEpochMilli()), pagination);
  }

  @Test
  void testSearchMessagesSemanticWithQuery() throws IOException {
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC,
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));

    final SemanticSearchQuery query = new SemanticSearchQuery()
        .text("query")
        .threadId(STREAM_ID)
        .fromDate(1_700_000_000_000L)
        .toDate(1_800_000_000_000L)
        .mode(SemanticSearchQuery.ModeEnum.ADVANCED)
        .semanticWeight(70)
        .exactWeight(30);
    final List<V4Message> messages = messageService.searchMessagesSemantic(query, new PaginationAttribute(0, 10));

    assertEquals(2, messages.size());
  }

  @Test
  void testSearchMessagesSemanticAdvancedModeWithoutWeights() {
    final SemanticSearchQuery query = new SemanticSearchQuery()
        .text("query")
        .mode(SemanticSearchQuery.ModeEnum.ADVANCED)
        .semanticWeight(70);

    assertThrows(IllegalArgumentException.class, () -> messageService.searchMessagesSemantic(query, null));
  }

  @Test
  void testSearchMessagesSemanticAdvancedModeWithWeightOutOfRange() {
    final SemanticSearchQuery query = new SemanticSearchQuery()
        .text("query")
        .mode(SemanticSearchQuery.ModeEnum.ADVANCED)
        .semanticWeight(101)
        .exactWeight(0);

    assertThrows(IllegalArgumentException.class, () -> messageService.searchMessagesSemantic(query, null));
  }

  @Test
  void testSearchMessagesSemanticObo() throws IOException {
    mockApiClient.onPost(V4_SEARCH_MESSAGES_SEMANTIC,
        JsonHelper.readFromClasspath("/message/get_message_stream_id.json"));

    messageService = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi, podApi,
        attachmentsApi, defaultApi, templateEngine, new RetryWithRecoveryBuilder<>());

    final List<V4Message> messages = messageService.obo(authSession).searchMessagesSemantic("query");

    assertEquals(2, messages.size());
  }

  @Test
  void testSend() throws IOException {
    mockApiClient.onPost(V4_STREAM_MESSAGE_CREATE.replace("{sid}", STREAM_ID),
        JsonHelper.readFromClasspath("/message/send_message.json"));

    final V4Message sentMessage = messageService.send(STREAM_ID, MESSAGE);

    assertEquals(MESSAGE_ID, sentMessage.getMessageId());
    assertEquals("gXFV8vN37dNqjojYS_y2wX___o2KxfmUdA", sentMessage.getStream().getStreamId());
  }

  @Test
  void testSendWithStreamObjectCallsSendWithStreamId() {
    MessageService service = spy(messageService);
    doReturn(new V4Message()).when(service).send(anyString(), anyString());

    final V4Stream v4Stream = new V4Stream().streamId(STREAM_ID);

    assertNotNull(service.send(v4Stream, MESSAGE));
    verify(service).send(STREAM_ID, MESSAGE);
  }

  @Test
  void testSendPassingMessageInstanceToStreamId(@TempDir Path tmpDir) throws IOException {
    Path tempFilePath = tmpDir.resolve("tempFile");
    try (OutputStream out = new FileOutputStream(tempFilePath.toFile())) {
      IOUtils.write("test", out, StandardCharsets.UTF_8);
    }

    mockApiClient.onPost(V4_STREAM_MESSAGE_CREATE.replace("{sid}", STREAM_ID),
        JsonHelper.readFromClasspath("/message/send_message.json"));

    try (InputStream inputStream = new FileInputStream(tempFilePath.toString())) {
      Message message = Message.builder()
          .content(MESSAGE)
          .addAttachment(inputStream, "test.png")
          .build();

      final V4Message sentMessage = messageService.send(STREAM_ID, message);

      assertEquals(MESSAGE_ID, sentMessage.getMessageId());
      assertEquals("gXFV8vN37dNqjojYS_y2wX___o2KxfmUdA", sentMessage.getStream().getStreamId());
    }
  }

  @Test
  void testSendPassingMessageInstanceToStream(@TempDir Path tmpDir) throws IOException {
    Path tempFilePath = tmpDir.resolve("tempFile");
    try (OutputStream out = new FileOutputStream(tempFilePath.toFile())) {
      IOUtils.write("test", out, StandardCharsets.UTF_8);
    }
    mockApiClient.onPost(V4_STREAM_MESSAGE_CREATE.replace("{sid}", STREAM_ID),
        JsonHelper.readFromClasspath("/message/send_message.json"));

    try (InputStream inputStream = new FileInputStream(tempFilePath.toString())) {
      Message message = Message.builder()
          .content(MESSAGE)
          .addAttachment(inputStream, "test.png")
          .build();

      final V4Message sentMessage = messageService.send(new V4Stream().streamId(STREAM_ID), message);

      assertEquals(MESSAGE_ID, sentMessage.getMessageId());
      assertEquals("gXFV8vN37dNqjojYS_y2wX___o2KxfmUdA", sentMessage.getStream().getStreamId());
    }
  }

  @Test
  void testSendPassingMessageInstanceToStreamWrongAttachmentName(@TempDir Path tmpDir) throws IOException {
    Path tempFilePath = tmpDir.resolve("tempFile");
    try (OutputStream out = new FileOutputStream(tempFilePath.toFile())) {
      IOUtils.write("test", out, StandardCharsets.UTF_8);
    }
    mockApiClient.onPost(V4_STREAM_MESSAGE_CREATE.replace("{sid}", STREAM_ID),
        JsonHelper.readFromClasspath("/message/send_message.json"));

    try (InputStream inputStream = new FileInputStream(tempFilePath.toString())) {
      assertThrows(MessageCreationException.class,
          () -> {
            final Message message = Message.builder()
                .content(MESSAGE)
                .addAttachment(inputStream, "wrong-name")
                .build();
            messageService.send(new V4Stream().streamId(STREAM_ID), message);
          });
    }
  }

  @Test
  void testMessageCreationFailed(@TempDir Path tmpDir) throws IOException {
    Path tempFilePath = tmpDir.resolve("tempFile");
    try (OutputStream out = new FileOutputStream(tempFilePath.toFile())) {
      IOUtils.write("test", out, StandardCharsets.UTF_8);
    }

    try (InputStream inputStream = new FileInputStream(tempFilePath.toString())) {
      assertThrows(MessageCreationException.class,
          () -> Message.builder()
              .content(MESSAGE)
              .addAttachment(inputStream, "test.png")
              .data(new MockObject("wrong object")).build());
    }
  }

  @Test
  void testMessageCreationFailsIfPreviewsNotAsManyAsAttachments() {
    final InputStream firstAttachment = IOUtils.toInputStream("First attachment", StandardCharsets.UTF_8);
    final InputStream secondAttachment = IOUtils.toInputStream("Second Attachment", StandardCharsets.UTF_8);
    final InputStream preview = IOUtils.toInputStream("Preview file", StandardCharsets.UTF_8);

    assertThrows(MessageCreationException.class,
        () -> Message.builder()
            .content(MESSAGE)
            .addAttachment(firstAttachment, "test1.txt")
            .addAttachment(secondAttachment, preview, "test2.txt", "application/octet-stream")
            .data(new MockObject("wrong object")).build());
  }

  @Test
  void testMessageCreationSuccess() {
    final InputStream inputStream = IOUtils.toInputStream("test string", StandardCharsets.UTF_8);
    final Message message =
        Message.builder().content(MESSAGE).addAttachment(inputStream, "test.doc").build();

    assertEquals("2.0", message.getVersion());
    assertEquals(MESSAGE, message.getContent());
    assertEquals("test.doc", message.getAttachments().get(0).getFilename());
  }

  @Test
  void testMessageUpdate() throws IOException {
    mockApiClient.onPost(V4_STREAM_MESSAGE_UPDATE.replace("{sid}", STREAM_ID).replace("{mid}", MESSAGE_ID),
        JsonHelper.readFromClasspath("/message/update_message.json"));

    final V4Message messageToUpdate = new V4Message().stream(new V4Stream().streamId(STREAM_ID)).messageId(MESSAGE_ID);
    final Message content = Message.builder().content("This is a message update").build();
    final V4Message updateMessage = this.messageService.update(messageToUpdate, content);

    assertEquals(MESSAGE_ID, updateMessage.getMessageId());
    assertEquals("gXFV8vN37dNqjojYS_y2wX___o2KxfmUdA", updateMessage.getStream().getStreamId());
    assertEquals("vanscOQk6IJXm-6XAN3B33___oiRvNNKdA", updateMessage.getInitialMessageId());
    assertEquals("j7-VAoCY_1pGAYSye_MtI3___oPXo8VHbQ", updateMessage.getReplacing());
    assertEquals(1599659432867L, updateMessage.getInitialTimestamp());
  }

  @Test
  void testMessageSilentUpdate() throws IOException {
    mockApiClient.onPost(V4_STREAM_MESSAGE_UPDATE.replace("{sid}", STREAM_ID).replace("{mid}", MESSAGE_ID),
        JsonHelper.readFromClasspath("/message/update_message.json"));

    final V4Message messageToUpdate = new V4Message().stream(new V4Stream().streamId(STREAM_ID)).messageId(MESSAGE_ID);
    final Message content = Message.builder().content("This is a message update with silent flag as false").silent(false).build();
    final V4Message updateMessage = this.messageService.update(messageToUpdate, content);

    assertEquals(MESSAGE_ID, updateMessage.getMessageId());
    assertEquals(false, updateMessage.getSilent());
  }

  private Map<String, Object> captureUpdateFormParams(Message message) throws IOException, ApiException {
    return captureUpdateFormParams(message, null);
  }

  private Map<String, Object> captureUpdateFormParams(Message message, AuthSession oboSession)
      throws IOException, ApiException {
    mockApiClient.onPost(V4_STREAM_MESSAGE_UPDATE.replace("{sid}", STREAM_ID).replace("{mid}", MESSAGE_ID),
        JsonHelper.readFromClasspath("/message/update_message.json"));

    final V4Message messageToUpdate = new V4Message().stream(new V4Stream().streamId(STREAM_ID)).messageId(MESSAGE_ID);

    final V4Message updateMessage;
    if (oboSession != null) {
      updateMessage = this.messageService.obo(oboSession).update(messageToUpdate, message);
    } else {
      updateMessage = this.messageService.update(messageToUpdate, message);
    }

    assertNotNull(updateMessage);
    assertEquals(MESSAGE_ID, updateMessage.getMessageId());

    final Map<String, String> expectedHeaders = new HashMap<>();
    expectedHeaders.put("sessionToken", oboSession != null ? oboSession.getSessionToken() : TOKEN);
    expectedHeaders.put("keyManagerToken", oboSession != null ? oboSession.getKeyManagerToken() : TOKEN);

    final ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);

    verify(agentClient)
        .invokeAPI(
            eq(String.format("/v4/stream/%s/message/%s/update", STREAM_ID, MESSAGE_ID)),
            eq("POST"),
            eq(Collections.emptyList()),
            isNull(),
            eq(expectedHeaders),
            eq(Collections.emptyMap()),
            captor.capture(),
            eq("application/json"),
            eq("multipart/form-data"),
            eq(new String[0]),
            any());

    return captor.getValue();
  }

  @Test
  void testUpdateWithAttachmentAndPreview() throws IOException, ApiException {
    final InputStream attachmentStream = IOUtils.toInputStream("Attached file", StandardCharsets.UTF_8);
    final InputStream previewStream = IOUtils.toInputStream("Preview file", StandardCharsets.UTF_8);
    final Message content = Message.builder()
        .content("This is a message update")
        .addAttachment(attachmentStream, previewStream, "file.txt", "text/plain")
        .build();

    final Map<String, Object> form = captureUpdateFormParams(content);

    final ApiClientBodyPart[] attachments = (ApiClientBodyPart[]) form.get("attachment");
    assertNotNull(attachments);
    assertEquals(1, attachments.length);
    assertEquals("file.txt", attachments[0].getFilename());
    assertEquals("text/plain", attachments[0].getContentType());

    final ApiClientBodyPart[] previews = (ApiClientBodyPart[]) form.get("preview");
    assertNotNull(previews);
    assertEquals(1, previews.length);
    assertEquals("preview-file.txt", previews[0].getFilename());
    assertEquals("text/plain", previews[0].getContentType());
  }

  @Test
  void testUpdateWithMultipleAttachments() throws IOException, ApiException {
    final InputStream firstAttachment = IOUtils.toInputStream("First attached file", StandardCharsets.UTF_8);
    final InputStream secondAttachment = IOUtils.toInputStream("Second attached file", StandardCharsets.UTF_8);
    final Message content = Message.builder()
        .content("This is a message update")
        .addAttachment(firstAttachment, "file1.txt")
        .addAttachment(secondAttachment, "file2.txt")
        .build();

    final Map<String, Object> form = captureUpdateFormParams(content);

    final ApiClientBodyPart[] attachments = (ApiClientBodyPart[]) form.get("attachment");
    assertNotNull(attachments);
    assertEquals(2, attachments.length);
    assertEquals("file1.txt", attachments[0].getFilename());
    assertEquals("file2.txt", attachments[1].getFilename());

    final ApiClientBodyPart[] previews = (ApiClientBodyPart[]) form.get("preview");
    assertNotNull(previews);
    assertEquals(0, previews.length);
  }

  @Test
  void testUpdateWithTextOnlySendsNoAttachmentOrPreviewParts() throws IOException, ApiException {
    final Message content = Message.builder().content("This is a message update with text only").build();

    final Map<String, Object> form = captureUpdateFormParams(content);

    final ApiClientBodyPart[] attachments = (ApiClientBodyPart[]) form.get("attachment");
    assertNotNull(attachments);
    assertEquals(0, attachments.length);

    final ApiClientBodyPart[] previews = (ApiClientBodyPart[]) form.get("preview");
    assertNotNull(previews);
    assertEquals(0, previews.length);
  }

  @Test
  void testUpdateWithAttachmentObo() throws IOException, ApiException {
    final AuthSession oboSession = mock(AuthSession.class);
    when(oboSession.getSessionToken()).thenReturn("oboSessionToken");
    when(oboSession.getKeyManagerToken()).thenReturn("oboKmToken");

    final InputStream attachmentStream = IOUtils.toInputStream("Attached file", StandardCharsets.UTF_8);
    final Message content = Message.builder()
        .content("This is an OBO message update")
        .addAttachment(attachmentStream, "obo-file.txt", "text/plain")
        .build();

    final Map<String, Object> form = captureUpdateFormParams(content, oboSession);

    final ApiClientBodyPart[] attachments = (ApiClientBodyPart[]) form.get("attachment");
    assertNotNull(attachments);
    assertEquals(1, attachments.length);
    assertEquals("obo-file.txt", attachments[0].getFilename());
    assertEquals("text/plain", attachments[0].getContentType());
  }

  @Test
  void testGetAttachment() throws ApiException {
    final String attachmentId = "attachmentId";

    doReturn(new byte[0]).when(attachmentsApi).v1StreamSidAttachmentGet(any(), any(), any(), any(), any());

    assertNotNull(messageService.getAttachment(STREAM_ID, MESSAGE_ID, attachmentId));
    verify(attachmentsApi).v1StreamSidAttachmentGet(eq(STREAM_ID), eq(attachmentId), eq(MESSAGE_ID), anyString(),
        anyString());
  }

  @Test
  void testGetAttachmentObo() throws ApiException {
    final String attachmentId = "attachmentId";

    doReturn(new byte[0]).when(attachmentsApi).v1StreamSidAttachmentGet(any(), any(), any(), any(), any());

    assertNotNull(messageService.obo(authSession).getAttachment(STREAM_ID, MESSAGE_ID, attachmentId));
    verify(attachmentsApi).v1StreamSidAttachmentGet(eq(STREAM_ID), eq(attachmentId), eq(MESSAGE_ID), anyString(),
        anyString());
  }

  @Test
  void testGetAttachmentThrowingApiException() throws ApiException {
    doThrow(new ApiException(400, "error")).when(attachmentsApi)
        .v1StreamSidAttachmentGet(any(), any(), any(), any(), any());

    assertThrows(ApiRuntimeException.class, () -> messageService.getAttachment(STREAM_ID, MESSAGE_ID, "attachmentId"));
  }

  @Test
  void testImportMessage() throws IOException {
    mockApiClient.onPost(V4_MESSAGE_IMPORT, JsonHelper.readFromClasspath("/message/import_message.json"));

    final List<V4ImportResponse> v4ImportResponses = messageService.importMessages(Collections.emptyList());
    assertEquals(1, v4ImportResponses.size());

    final V4ImportResponse v4ImportResponse = v4ImportResponses.get(0);
    assertEquals("gfAq8THE-rtVKBAMP6aJPH___ouMxrzTbQ", v4ImportResponse.getMessageId());
    assertEquals("fooChat", v4ImportResponse.getOriginatingSystemId());
  }

  @Test
  void testSuppressMessage() throws IOException {
    mockApiClient.onPost(V1_MESSAGE_SUPPRESSION.replace("{id}", MESSAGE_ID),
        JsonHelper.readFromClasspath("/message/suppress_message.json"));

    final MessageSuppressionResponse messageSuppressionResponse = messageService.suppressMessage(MESSAGE_ID);
    assertEquals(true, messageSuppressionResponse.getSuppressed());
    assertEquals("FB2h29Egp6X_r3_K7cuuE3___ouM3iRdbQ", messageSuppressionResponse.getMessageId());
  }

  @Test
  void testGetMessageStatus() throws IOException {
    mockApiClient.onGet(V1_MESSAGE_STATUS.replace("{mid}", MESSAGE_ID),
        JsonHelper.readFromClasspath("/message/get_message_status.json"));

    final MessageStatus messageStatus = messageService.getMessageStatus(MESSAGE_ID);
    assertNotNull(messageStatus.getAuthor());
    assertEquals(1, messageStatus.getRead().size());
    assertEquals(1, messageStatus.getDelivered().size());
    assertEquals(0, messageStatus.getSent().size());
  }

  @Test
  void testGetAttachmentTypes() throws IOException {
    mockApiClient.onGet(V1_ALLOWED_TYPES,
        JsonHelper.readFromClasspath("/message/get_attachment_types.json"));

    assertEquals(Arrays.asList(".csv", ".gif"), messageService.getAttachmentTypes());
  }

  @Test
  void testGetAttachmentTypesInOboMode() throws IOException {
    mockApiClient.onGet(V1_ALLOWED_TYPES,
        JsonHelper.readFromClasspath("/message/get_attachment_types.json"));

    assertEquals(Arrays.asList(".csv", ".gif"), messageService.obo(this.authSession).getAttachmentTypes());
  }

  @Test
  void testGetMessage() throws IOException {
    mockApiClient.onGet(V1_MESSAGE_GET.replace("{id}", MESSAGE_ID),
        JsonHelper.readFromClasspath("/message/get_message.json"));

    final V4Message message = messageService.getMessage(MESSAGE_ID);
    assertEquals("E_U_0jnuzmQcBOr1CIGPqX___ouMNdY5bQ", message.getMessageId());
    assertEquals("gXFV8vN37dNqjojYS_y2wX___o2KxfmUdA", message.getStream().getStreamId());
  }

  @Test
  void testGetMessage_base64() throws IOException {
    mockApiClient.onGet(V1_MESSAGE_GET.replace("{id}", "E_U_0jnuzmQcBOr1CIGPqX___ouMNdY5bQ"),
        JsonHelper.readFromClasspath("/message/get_message.json"));

    final V4Message message = messageService.getMessage(fromUrlSafeId("E_U_0jnuzmQcBOr1CIGPqX___ouMNdY5bQ"));

    assertEquals("E_U_0jnuzmQcBOr1CIGPqX___ouMNdY5bQ", message.getMessageId());
  }

  @Test
  void testListAttachments() throws IOException {
    mockApiClient.onGet(V1_STREAM_ATTACHMENTS.replace("{sid}", STREAM_ID),
        JsonHelper.readFromClasspath("/stream/list_attachments.json"));

    List<StreamAttachmentItem> attachments =
        messageService.listAttachments(STREAM_ID, null, null, null, AttachmentSort.ASC);

    assertEquals(2, attachments.size());
  }

  @Test
  void testListAttachmentsObo() throws IOException {
    mockApiClient.onGet(V1_STREAM_ATTACHMENTS.replace("{sid}", STREAM_ID),
        JsonHelper.readFromClasspath("/stream/list_attachments.json"));

    List<StreamAttachmentItem> attachments =
        messageService.obo(authSession).listAttachments(STREAM_ID, null, null, null, AttachmentSort.ASC);

    assertEquals(2, attachments.size());
  }

  @Test
  void testListAttachmentWithSortDirAsc() throws ApiException {
    doReturn(Collections.emptyList()).when(streamsApi)
        .v1StreamsSidAttachmentsGet(any(), any(), any(), any(), any(), any());

    assertNotNull(messageService.listAttachments(STREAM_ID, null, null, null, AttachmentSort.ASC));
    verify(streamsApi).v1StreamsSidAttachmentsGet(eq(STREAM_ID), any(), any(), any(), eq("ASC"), any());
  }

  @Test
  void testListAttachmentWithSortDirDesc() throws ApiException {
    doReturn(Collections.emptyList()).when(streamsApi)
        .v1StreamsSidAttachmentsGet(any(), any(), any(), any(), any(), any());

    assertNotNull(messageService.listAttachments(STREAM_ID, null, null, null, AttachmentSort.DESC));
    verify(streamsApi).v1StreamsSidAttachmentsGet(eq(STREAM_ID), any(), any(), any(), eq("DESC"), any());
  }

  @Test
  void testListAttachmentWithSortDirNull() throws ApiException {
    doReturn(Collections.emptyList()).when(streamsApi)
        .v1StreamsSidAttachmentsGet(any(), any(), any(), any(), any(), any());

    assertNotNull(messageService.listAttachments(STREAM_ID, null, null, null, null));
    verify(streamsApi).v1StreamsSidAttachmentsGet(eq(STREAM_ID), any(), any(), any(), eq("ASC"), any());
  }

  @Test
  void testListMessageReceipts() throws IOException {
    mockApiClient.onGet(V1_MESSAGE_RECEIPTS.replace("{messageId}", MESSAGE_ID),
        JsonHelper.readFromClasspath("/message/get_receipt_details.json"));

    final MessageReceiptDetailResponse messageReceiptDetailResponse = messageService.listMessageReceipts(MESSAGE_ID);
    assertEquals("bot-name", messageReceiptDetailResponse.getCreator().getName());
    assertEquals("gXFV8vN37dNqjojYS/y2wX///o2KxfmUdA==", messageReceiptDetailResponse.getStream().getId());
    assertEquals(2, messageReceiptDetailResponse.getDeliveryReceiptCount());
    assertEquals(2, messageReceiptDetailResponse.getMessageReceiptDetail().size());
  }

  @Test
  void testGetMessageRelationships() throws IOException {
    mockApiClient.onGet(V1_MESSAGE_RELATIONSHIPS.replace("{messageId}", MESSAGE_ID),
        JsonHelper.readFromClasspath("/message/get_message_relationships.json"));

    final MessageMetadataResponse messageRelationships = messageService.getMessageRelationships(MESSAGE_ID);
    assertEquals("kWpOSc30hEJtOoT89gLinH///ouMyhHwdA==", messageRelationships.getMessageId());
    assertEquals(MessageMetadataResponseParent.RelationshipTypeEnum.REPLY,
        messageRelationships.getParent().getRelationshipType());
    assertEquals("FB2h29Egp6X/r3/K7cuuE3///ouM3iRdbQ==", messageRelationships.getParent().getMessageId());
  }

  @Test
  @ExtendWith(BdkMockServerExtension.class)
  void testDoSend(final BdkMockServer mockServer) throws IOException, ApiException {
    final Message message = Message.builder()
        .content("<MessageML>Hello world</MessageML>")
        .build();

    assertInvokeApiCalledWithCorrectParams(mockServer, message, Collections.emptyList(), Collections.emptyList());
  }

  @Test
  @ExtendWith(BdkMockServerExtension.class)
  void testDoSendWithAttachment(final BdkMockServer mockServer) throws IOException, ApiException {
    final Message message = Message.builder()
        .content("<MessageML>Hello world</MessageML>")
        .addAttachment(IOUtils.toInputStream("Attached file", StandardCharsets.UTF_8), "file.txt")
        .build();

    assertInvokeApiCalledWithCorrectParams(mockServer, message,
        Collections.singletonList("file.txt"), Collections.emptyList());

  }

  @Test
  @ExtendWith(BdkMockServerExtension.class)
  void testDoSendWithAttachmentAndPreview(final BdkMockServer mockServer) throws IOException, ApiException {
    final Message message = Message.builder()
        .content("<MessageML>Hello world</MessageML>")
        .addAttachment(IOUtils.toInputStream("Attached file", StandardCharsets.UTF_8),
            IOUtils.toInputStream("Preview file", StandardCharsets.UTF_8), "file.txt", "application/octet-stream")
        .build();

    assertInvokeApiCalledWithCorrectParams(mockServer, message,
        Collections.singletonList("file.txt"), Collections.singletonList("preview-file.txt"));
  }

  @Test
  @ExtendWith(BdkMockServerExtension.class)
  void testDoSendBlast(final BdkMockServer mockServer) throws IOException, ApiException {
    final Message message = Message.builder()
        .content("<MessageML>Hello world</MessageML>")
        .addAttachment(IOUtils.toInputStream("Attached file", StandardCharsets.UTF_8),
            IOUtils.toInputStream("Preview file", StandardCharsets.UTF_8), "file.txt", "application/octet-stream")
        .build();

    ApiClient agentClient = spy(mockServer.newApiClient("/agent"));
    messageService = new MessageService(new MessagesApi(agentClient), null, null, null, null, null, null, authSession,
        templateEngine, new RetryWithRecoveryBuilder<>());

    final String response = JsonHelper.readFromClasspath("/message/blast_message.json");
    mockServer.onPost(V4_BLAST_MESSAGE, res -> res.withBody(response));

    final V4MessageBlastResponse blastResponse =
        messageService.send(Arrays.asList("sid1", "sid2"), message);

    //assert on response body
    assertNotNull(blastResponse);
    assertEquals(2, blastResponse.getMessages().size());

    //assert on arguments passed to invokeApi
    Map<String, String> expectedHeaders = new HashMap<>();
    expectedHeaders.put("sessionToken", TOKEN);
    expectedHeaders.put("keyManagerToken", TOKEN);

    final ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);

    verify(agentClient)
        .invokeAPI(
            eq("/v4/message/blast"),
            eq("POST"),
            eq(Collections.emptyList()),
            isNull(),
            eq(expectedHeaders),
            eq(Collections.emptyMap()),
            captor.capture(),
            eq("application/json"),
            eq("multipart/form-data"),
            eq(new String[0]),
            any());

    //assert on form fields not related to attachments
    final Map<String, Object> value = captor.getValue();
    assertEquals(message.getContent(), value.get("message"));
    assertEquals(message.getData(), value.get("data"));
    assertEquals(message.getVersion(), value.get("version"));
    assertEquals("sid1,sid2", value.get("sids"));

    //assert on attachments and previews
    List<String> attachmentFileNames = Stream.of((ApiClientBodyPart[]) value.get("attachment"))
        .map(ApiClientBodyPart::getFilename)
        .collect(Collectors.toList());

    List<String> previewFileNames = Stream.of((ApiClientBodyPart[]) value.get("preview"))
        .map(ApiClientBodyPart::getFilename)
        .collect(Collectors.toList());

    assertEquals(Collections.singletonList("file.txt"), attachmentFileNames);
    assertEquals(Collections.singletonList("preview-file.txt"), previewFileNames);
  }

  private void assertInvokeApiCalledWithCorrectParams(final BdkMockServer mockServer, Message message,
      List<String> expectedAttachmentFilenames, List<String> expectedPreviewFilenames)
      throws IOException, ApiException {
    ApiClient agentClient = spy(mockServer.newApiClient("/agent"));
    messageService = new MessageService(new MessagesApi(agentClient), null, null, null, null, null, null, authSession,
        templateEngine, new RetryWithRecoveryBuilder<>());

    final String response = JsonHelper.readFromClasspath("/message/send_message.json");
    mockServer.onPost("/agent/v4/stream/streamid/message/create", res -> res.withBody(response));

    final V4Message sentMessage = messageService.send("streamId", message);

    //assert on response body
    assertNotNull(sentMessage);
    assertEquals(MESSAGE_ID, sentMessage.getMessageId());
    assertEquals("gXFV8vN37dNqjojYS_y2wX___o2KxfmUdA", sentMessage.getStream().getStreamId());

    //assert on arguments passed to invokeApi
    Map<String, String> expectedHeaders = new HashMap<>();
    expectedHeaders.put("sessionToken", TOKEN);
    expectedHeaders.put("keyManagerToken", TOKEN);

    final ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);

    verify(agentClient)
        .invokeAPI(
            eq("/v4/stream/streamId/message/create"),
            eq("POST"),
            eq(Collections.emptyList()),
            isNull(),
            eq(expectedHeaders),
            eq(Collections.emptyMap()),
            captor.capture(),
            eq("application/json"),
            eq("multipart/form-data"),
            eq(new String[0]),
            any());

    //assert on form fields not related to attachments
    final Map<String, Object> value = captor.getValue();
    assertEquals(message.getContent(), value.get("message"));
    assertEquals(message.getData(), value.get("data"));
    assertEquals(message.getVersion(), value.get("version"));

    //assert on attachments and previews
    List<String> attachmentFileNames = Stream.of((ApiClientBodyPart[]) value.get("attachment"))
        .map(ApiClientBodyPart::getFilename)
        .collect(Collectors.toList());

    List<String> previewFileNames = Stream.of((ApiClientBodyPart[]) value.get("preview"))
        .map(ApiClientBodyPart::getFilename)
        .collect(Collectors.toList());

    assertEquals(expectedAttachmentFilenames, attachmentFileNames);
    assertEquals(expectedPreviewFilenames, previewFileNames);
  }

  // Task 9.5: MessageSenderOverride delegation tests

  @Test
  void shouldDelegateSendToOverrideWhenRegistered() throws Exception {
    com.symphony.bdk.core.extension.MessageSenderOverride override =
        mock(com.symphony.bdk.core.extension.MessageSenderOverride.class);
    V4Message expected = new V4Message().messageId("override-msg");
    when(override.send(eq(authSession), eq(STREAM_ID), any(Message.class))).thenReturn(expected);

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), override);

    V4Message result = serviceWithOverride.send(STREAM_ID, Message.builder().content(MESSAGE).build());

    assertEquals("override-msg", result.getMessageId());
    // Task 4.2: bot-context call passes the bot AuthSession to the override
    verify(override).send(eq(authSession), eq(STREAM_ID), any(Message.class));
  }

  @Test
  void shouldDelegateUpdateToOverrideWhenRegistered() throws Exception {
    com.symphony.bdk.core.extension.MessageSenderOverride override =
        mock(com.symphony.bdk.core.extension.MessageSenderOverride.class);
    V4Message expected = new V4Message().messageId("updated-msg");
    when(override.update(eq(authSession), eq(STREAM_ID), eq(MESSAGE_ID), any(Message.class))).thenReturn(expected);

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), override);

    V4Message result = serviceWithOverride.update(STREAM_ID, MESSAGE_ID, Message.builder().content(MESSAGE).build());

    assertEquals("updated-msg", result.getMessageId());
    verify(override).update(eq(authSession), eq(STREAM_ID), eq(MESSAGE_ID), any(Message.class));
  }

  @Test
  void shouldDelegateBlastToOverrideWhenRegistered() throws Exception {
    com.symphony.bdk.core.extension.MessageSenderOverride override =
        mock(com.symphony.bdk.core.extension.MessageSenderOverride.class);
    V4MessageBlastResponse expected = new V4MessageBlastResponse();
    when(override.blast(eq(authSession), any(), any(Message.class))).thenReturn(expected);

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), override);

    V4MessageBlastResponse result = serviceWithOverride.send(
        Collections.singletonList(STREAM_ID), Message.builder().content(MESSAGE).build());

    assertNotNull(result);
    verify(override).blast(eq(authSession), any(), any(Message.class));
  }

  @Test
  void shouldUseLegacyApiWhenNoOverride() throws Exception {
    mockApiClient.onPost(V4_STREAM_MESSAGE_CREATE.replace("{sid}", STREAM_ID),
        JsonHelper.readFromClasspath("/message/send_message.json"));

    V4Message result = messageService.send(STREAM_ID, Message.builder().content(MESSAGE).build());

    assertEquals(MESSAGE_ID, result.getMessageId());
  }

  @Test
  void shouldDelegateSendThroughOboWhenOverrideRegistered() throws Exception {
    com.symphony.bdk.core.extension.MessageSenderOverride override =
        mock(com.symphony.bdk.core.extension.MessageSenderOverride.class);
    AuthSession oboSession = mock(AuthSession.class);
    V4Message expected = new V4Message().messageId("obo-override-msg");
    when(override.send(eq(oboSession), eq(STREAM_ID), any(Message.class))).thenReturn(expected);

    // Override is passed through OBO
    MessageService serviceWithOverrideAndOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi,
        streamsApi, podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(),
        override);

    OboMessageService oboService = serviceWithOverrideAndOverride.obo(oboSession);
    V4Message result = oboService.send(STREAM_ID, Message.builder().content(MESSAGE).build());

    assertEquals("obo-override-msg", result.getMessageId());
    // Task 4.3/4.4: OBO call passes the OBO AuthSession, not the bot session
    verify(override).send(eq(oboSession), eq(STREAM_ID), any(Message.class));
  }

  // Task 5.3-5.6: MessageRetrieverOverride delegation tests

  @Test
  void shouldDelegateListMessagesToOverrideWhenRegistered() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    V4Message expected = new V4Message().messageId("override-listed-msg");
    Instant since = Instant.now();
    when(override.listMessages(eq(authSession), eq(STREAM_ID), eq(since), isNull(), isNull()))
        .thenReturn(Collections.singletonList(expected));

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    List<V4Message> result = serviceWithOverride.listMessages(STREAM_ID, since);

    assertEquals(Collections.singletonList("override-listed-msg"),
        result.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
    verify(override).listMessages(eq(authSession), eq(STREAM_ID), eq(since), isNull(), isNull());
  }

  @Test
  void shouldDelegateSearchMessagesToOverrideWhenRegistered() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    V4Message expected = new V4Message().messageId("override-search-msg");
    final MessageSearchQuery query = new MessageSearchQuery();
    when(override.searchMessages(eq(authSession), eq(query), isNull(), isNull()))
        .thenReturn(Collections.singletonList(expected));

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    List<V4Message> result = serviceWithOverride.searchMessages(query);

    assertEquals(Collections.singletonList("override-search-msg"),
        result.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
    verify(override).searchMessages(eq(authSession), eq(query), isNull(), isNull());
  }

  @Test
  void shouldDelegateSearchMessagesSemanticToOverrideWhenRegistered() throws Exception {
    // only the legacy method is stubbed, the default query-based method is really called
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class, CALLS_REAL_METHODS);
    V4Message expected = new V4Message().messageId("override-semantic-msg");
    doReturn(Collections.singletonList(expected)).when(override)
        .searchMessagesSemantic(eq(authSession), eq("query"), isNull(), isNull());

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    List<V4Message> result = serviceWithOverride.searchMessagesSemantic("query");

    assertEquals(Collections.singletonList("override-semantic-msg"),
        result.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
    verify(override).searchMessagesSemantic(eq(authSession), eq("query"), isNull(), isNull());
  }

  @Test
  void shouldDelegateSearchMessagesSemanticWithDateRangeToOverrideWhenRegistered() throws Exception {
    // only the date range method is stubbed, the default query-based method is really called
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class, CALLS_REAL_METHODS);
    final Instant from = Instant.parse("2026-07-23T00:00:00Z");
    final Instant to = Instant.parse("2026-07-26T00:00:00Z");
    V4Message expected = new V4Message().messageId("override-semantic-msg");
    doReturn(Collections.singletonList(expected)).when(override)
        .searchMessagesSemantic(eq(authSession), eq("query"), isNull(), eq(from), eq(to), isNull());

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    List<V4Message> result = serviceWithOverride.searchMessagesSemantic("query", null, from, to, null);

    assertEquals(Collections.singletonList("override-semantic-msg"),
        result.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
    verify(override).searchMessagesSemantic(eq(authSession), eq("query"), isNull(), eq(from), eq(to), isNull());
  }

  @Test
  void overrideWithoutDateRangeSupport_rejectsSemanticSearchWithDateRange() {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        new com.symphony.bdk.core.extension.MessageRetrieverOverride() {
          @Override
          public List<V4Message> listMessages(AuthSession session, String streamId, Instant since, Instant until,
              PaginationAttribute pagination) {
            return Collections.emptyList();
          }

          @Override
          public List<V4Message> searchMessages(AuthSession session, MessageSearchQuery query,
              PaginationAttribute pagination, com.symphony.bdk.core.service.message.model.SortDir sortDir) {
            return Collections.emptyList();
          }

          @Override
          public List<V4Message> searchMessagesSemantic(AuthSession session, String query, String streamId,
              PaginationAttribute pagination) {
            return Collections.emptyList();
          }

          @Override
          public V4Message getMessage(AuthSession session, String messageId) {
            return null;
          }
        };

    assertThrows(UnsupportedOperationException.class, () -> override.searchMessagesSemantic(authSession, "query",
        null, Instant.parse("2026-07-23T00:00:00Z"), null, null));
    assertThrows(UnsupportedOperationException.class, () -> override.searchMessagesSemantic(authSession,
        new SemanticSearchQuery().text("query").fromDate(1_700_000_000_000L), null));
  }

  @Test
  void shouldRejectSemanticSearchModeWhenOverrideOnlyImplementsLegacyMethods() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class, CALLS_REAL_METHODS);

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    final SemanticSearchQuery query = new SemanticSearchQuery().text("query").mode(SemanticSearchQuery.ModeEnum.EXACT);
    RuntimeException thrown =
        assertThrows(RuntimeException.class, () -> serviceWithOverride.searchMessagesSemantic(query, null));

    assertEquals(com.symphony.bdk.core.extension.exception.BdkExtensionException.class, thrown.getCause().getClass());
    assertEquals(UnsupportedOperationException.class, thrown.getCause().getCause().getClass());
    verify(override, never()).searchMessagesSemantic(any(), anyString(), any(), any());
    verify(override, never()).searchMessagesSemantic(any(), anyString(), any(), any(), any(), any());
  }

  @Test
  void shouldIgnoreSemanticSearchWeightsOutsideAdvancedModeWhenOverrideOnlyImplementsLegacyMethods()
      throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class, CALLS_REAL_METHODS);
    V4Message expected = new V4Message().messageId("override-semantic-msg");
    doReturn(Collections.singletonList(expected)).when(override)
        .searchMessagesSemantic(eq(authSession), eq("query"), isNull(), isNull());

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    final SemanticSearchQuery query = new SemanticSearchQuery()
        .text("query")
        .mode(SemanticSearchQuery.ModeEnum.BALANCED)
        .semanticWeight(70)
        .exactWeight(30);
    List<V4Message> result = serviceWithOverride.searchMessagesSemantic(query, null);

    assertEquals(Collections.singletonList("override-semantic-msg"),
        result.stream().map(V4Message::getMessageId).collect(Collectors.toList()));
    verify(override).searchMessagesSemantic(eq(authSession), eq("query"), isNull(), isNull());
  }

  @Test
  void shouldPassFullSemanticSearchQueryToOverrideWithUrlSafeThreadId() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    when(override.searchMessagesSemantic(eq(authSession), any(SemanticSearchQuery.class), any(PaginationAttribute.class)))
        .thenReturn(Collections.emptyList());

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    final PaginationAttribute pagination = new PaginationAttribute(0, 10);
    serviceWithOverride.searchMessagesSemantic(new SemanticSearchQuery()
        .text("query")
        .threadId("ab+/")
        .fromDate(1_700_000_000_000L)
        .toDate(1_800_000_000_000L)
        .mode(SemanticSearchQuery.ModeEnum.EXACT), pagination);

    final ArgumentCaptor<SemanticSearchQuery> captor = ArgumentCaptor.forClass(SemanticSearchQuery.class);
    verify(override).searchMessagesSemantic(eq(authSession), captor.capture(), eq(pagination));
    final SemanticSearchQuery passed = captor.getValue();
    assertEquals("query", passed.getText());
    assertEquals("ab-_", passed.getThreadId());
    assertEquals(1_700_000_000_000L, passed.getFromDate());
    assertEquals(1_800_000_000_000L, passed.getToDate());
    assertEquals(SemanticSearchQuery.ModeEnum.EXACT, passed.getMode());
  }

  @Test
  void shouldDelegateGetMessageToOverrideWhenRegistered() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    V4Message expected = new V4Message().messageId("override-get-msg");
    when(override.getMessage(eq(authSession), eq(MESSAGE_ID))).thenReturn(expected);

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    V4Message result = serviceWithOverride.getMessage(MESSAGE_ID);

    assertEquals("override-get-msg", result.getMessageId());
    // Task 4.2: bot-context call passes the bot AuthSession to the override
    verify(override).getMessage(eq(authSession), eq(MESSAGE_ID));
  }

  @Test
  void shouldUseLegacyApiWhenNoRetrieverOverride() throws IOException {
    mockApiClient.onGet(V1_MESSAGE_GET.replace("{id}", MESSAGE_ID),
        JsonHelper.readFromClasspath("/message/get_message.json"));

    final V4Message message = messageService.getMessage(MESSAGE_ID);

    assertEquals("E_U_0jnuzmQcBOr1CIGPqX___ouMNdY5bQ", message.getMessageId());
  }

  @Test
  void retrieverAndSenderOverridesShouldBeIndependent() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride retrieverOverride =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    V4Message overriddenMessage = new V4Message().messageId("override-get-msg");
    when(retrieverOverride.getMessage(eq(authSession), eq(MESSAGE_ID))).thenReturn(overriddenMessage);

    MessageService serviceWithRetrieverOnly = new MessageService(messagesApi, messageApi, messageSuppressionApi,
        streamsApi, podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(),
        null, retrieverOverride);

    // retriever override is used for reads
    assertEquals("override-get-msg", serviceWithRetrieverOnly.getMessage(MESSAGE_ID).getMessageId());

    // send still goes through the legacy agent API since no sender override is registered
    mockApiClient.onPost(V4_STREAM_MESSAGE_CREATE.replace("{sid}", STREAM_ID),
        JsonHelper.readFromClasspath("/message/send_message.json"));
    final V4Message sentMessage = serviceWithRetrieverOnly.send(STREAM_ID, MESSAGE);
    assertEquals(MESSAGE_ID, sentMessage.getMessageId());
  }

  @Test
  void shouldThreadRetrieverOverrideThroughObo() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    AuthSession oboSession = mock(AuthSession.class);
    V4Message expected = new V4Message().messageId("obo-override-get-msg");
    when(override.getMessage(eq(oboSession), eq(MESSAGE_ID))).thenReturn(expected);

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    OboMessageService oboService = serviceWithOverride.obo(oboSession);
    V4Message result = oboService.getMessage(MESSAGE_ID);

    assertEquals("obo-override-get-msg", result.getMessageId());
    // Task 4.3/4.4: OBO call passes the OBO AuthSession, not the bot session
    verify(override).getMessage(eq(oboSession), eq(MESSAGE_ID));
  }

  @Test
  void shouldWrapRetrieverOverrideExceptionAsBdkExtensionException() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    when(override.getMessage(eq(authSession), eq(MESSAGE_ID))).thenThrow(new IllegalStateException("boom"));

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    RuntimeException thrown = assertThrows(RuntimeException.class, () -> serviceWithOverride.getMessage(MESSAGE_ID));
    assertEquals(com.symphony.bdk.core.extension.exception.BdkExtensionException.class, thrown.getCause().getClass());
    assertEquals(IllegalStateException.class, thrown.getCause().getCause().getClass());
  }

  @Test
  void shouldPropagateCancellationExceptionFromOverrideWithoutWrapping() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    when(override.getMessage(eq(authSession), eq(MESSAGE_ID))).thenThrow(new CancellationException("cancelled"));

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    assertThrows(CancellationException.class, () -> serviceWithOverride.getMessage(MESSAGE_ID));
  }

  @Test
  void shouldPropagateCancellationExceptionWhenOverrideThrowsInterruptedException() throws Exception {
    com.symphony.bdk.core.extension.MessageRetrieverOverride override =
        mock(com.symphony.bdk.core.extension.MessageRetrieverOverride.class);
    when(override.getMessage(eq(authSession), eq(MESSAGE_ID))).thenThrow(new InterruptedException("interrupted"));

    MessageService serviceWithOverride = new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi,
        podApi, attachmentsApi, defaultApi, authSession, templateEngine, new RetryWithRecoveryBuilder<>(), null,
        override);

    try {
      assertThrows(CancellationException.class, () -> serviceWithOverride.getMessage(MESSAGE_ID));
      org.junit.jupiter.api.Assertions.assertTrue(Thread.currentThread().isInterrupted());
    } finally {
      Thread.interrupted(); // Clear interrupted status
    }
  }

  private static class MockObject {
    private String content;

    MockObject(String content) {
      this.content = content;
    }

  }

}
