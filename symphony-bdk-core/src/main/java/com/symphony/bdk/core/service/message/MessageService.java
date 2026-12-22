package com.symphony.bdk.core.service.message;

import static com.symphony.bdk.core.util.IdUtil.toUrlSafeIdIfNeeded;
import static com.symphony.bdk.http.api.util.InterruptionUtil.checkInterruptionAndThrow;
import static java.util.Collections.emptyList;
import static java.util.Collections.emptyMap;
import static org.apache.commons.lang3.StringUtils.equalsAny;

import com.symphony.bdk.core.auth.AuthSession;
import com.symphony.bdk.core.extension.MessageRetrieverOverride;
import com.symphony.bdk.core.extension.MessageSenderOverride;
import com.symphony.bdk.core.extension.exception.BdkExtensionException;
import com.symphony.bdk.core.retry.RetryWithRecovery;
import com.symphony.bdk.core.retry.RetryWithRecoveryBuilder;
import com.symphony.bdk.core.retry.function.SupplierWithApiException;
import com.symphony.bdk.core.service.OboService;
import com.symphony.bdk.core.service.message.model.Attachment;
import com.symphony.bdk.core.service.message.model.Message;
import com.symphony.bdk.core.service.message.model.SortDir;
import com.symphony.bdk.core.service.pagination.model.PaginationAttribute;
import com.symphony.bdk.core.service.stream.constant.AttachmentSort;
import com.symphony.bdk.gen.api.AttachmentsApi;
import com.symphony.bdk.gen.api.DefaultApi;
import com.symphony.bdk.gen.api.MessageApi;
import com.symphony.bdk.gen.api.MessageSuppressionApi;
import com.symphony.bdk.gen.api.MessagesApi;
import com.symphony.bdk.gen.api.PodApi;
import com.symphony.bdk.gen.api.StreamsApi;
import com.symphony.bdk.gen.api.model.MessageMetadataResponse;
import com.symphony.bdk.gen.api.model.MessageReceiptDetailResponse;
import com.symphony.bdk.gen.api.model.MessageSearchQuery;
import com.symphony.bdk.gen.api.model.MessageStatus;
import com.symphony.bdk.gen.api.model.MessageSuppressionResponse;
import com.symphony.bdk.gen.api.model.SemanticSearchQuery;
import com.symphony.bdk.gen.api.model.V4ConversationBlocks;
import com.symphony.bdk.gen.api.model.StreamAttachmentItem;
import com.symphony.bdk.gen.api.model.V4ImportResponse;
import com.symphony.bdk.gen.api.model.V4ImportedMessage;
import com.symphony.bdk.gen.api.model.V4Message;
import com.symphony.bdk.gen.api.model.V4MessageBlastResponse;
import com.symphony.bdk.gen.api.model.V4Stream;
import com.symphony.bdk.http.api.ApiClient;
import com.symphony.bdk.http.api.ApiClientBodyPart;
import com.symphony.bdk.http.api.ApiException;
import com.symphony.bdk.http.api.util.ApiUtils;
import com.symphony.bdk.http.api.util.TypeReference;
import com.symphony.bdk.template.api.TemplateEngine;

import lombok.extern.slf4j.Slf4j;
import org.apiguardian.api.API;
import org.jspecify.annotations.Nullable;

import java.io.File;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Service class for managing messages.
 *
 * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Message API</a>
 */
@Slf4j
@API(status = API.Status.STABLE)
public class MessageService implements OboMessageService, OboService<OboMessageService> {

  private final MessagesApi messagesApi;
  private final MessageApi messageApi;
  private final MessageSuppressionApi messageSuppressionApi;
  private final StreamsApi streamsApi;
  private final PodApi podApi;
  private final AttachmentsApi attachmentsApi;
  private final DefaultApi defaultApi;
  private final AuthSession authSession;
  private final TemplateEngine templateEngine;
  private final RetryWithRecoveryBuilder<?> retryBuilder;
  @Nullable
  private final MessageSenderOverride senderOverride;
  @Nullable
  private final MessageRetrieverOverride retrieverOverride;

  public MessageService(
      final MessagesApi messagesApi,
      final MessageApi messageApi,
      final MessageSuppressionApi messageSuppressionApi,
      final StreamsApi streamsApi,
      final PodApi podApi,
      final AttachmentsApi attachmentsApi,
      final DefaultApi defaultApi,
      final AuthSession authSession,
      final TemplateEngine templateEngine,
      final RetryWithRecoveryBuilder<?> retryBuilder
  ) {
    this(messagesApi, messageApi, messageSuppressionApi, streamsApi, podApi, attachmentsApi, defaultApi,
        authSession, templateEngine, retryBuilder, null);
  }

  public MessageService(
      final MessagesApi messagesApi,
      final MessageApi messageApi,
      final MessageSuppressionApi messageSuppressionApi,
      final StreamsApi streamsApi,
      final PodApi podApi,
      final AttachmentsApi attachmentsApi,
      final DefaultApi defaultApi,
      final AuthSession authSession,
      final TemplateEngine templateEngine,
      final RetryWithRecoveryBuilder<?> retryBuilder,
      @Nullable final MessageSenderOverride senderOverride
  ) {
    this(messagesApi, messageApi, messageSuppressionApi, streamsApi, podApi, attachmentsApi, defaultApi,
        authSession, templateEngine, retryBuilder, senderOverride, null);
  }

  public MessageService(
      final MessagesApi messagesApi,
      final MessageApi messageApi,
      final MessageSuppressionApi messageSuppressionApi,
      final StreamsApi streamsApi,
      final PodApi podApi,
      final AttachmentsApi attachmentsApi,
      final DefaultApi defaultApi,
      final AuthSession authSession,
      final TemplateEngine templateEngine,
      final RetryWithRecoveryBuilder<?> retryBuilder,
      @Nullable final MessageSenderOverride senderOverride,
      @Nullable final MessageRetrieverOverride retrieverOverride
  ) {
    this.messagesApi = messagesApi;
    this.messageApi = messageApi;
    this.messageSuppressionApi = messageSuppressionApi;
    this.streamsApi = streamsApi;
    this.podApi = podApi;
    this.attachmentsApi = attachmentsApi;
    this.authSession = authSession;
    this.templateEngine = templateEngine;
    this.defaultApi = defaultApi;
    this.senderOverride = senderOverride;
    this.retrieverOverride = retrieverOverride;
    this.retryBuilder = RetryWithRecoveryBuilder.copyWithoutRecoveryStrategies(retryBuilder)
        .recoveryStrategy(ApiException::isUnauthorized, authSession::refresh);
  }

  public MessageService(
      final MessagesApi messagesApi,
      final MessageApi messageApi,
      final MessageSuppressionApi messageSuppressionApi,
      final StreamsApi streamsApi,
      final PodApi podApi,
      final AttachmentsApi attachmentsApi,
      final DefaultApi defaultApi,
      final TemplateEngine templateEngine,
      final RetryWithRecoveryBuilder<?> retryBuilder
  ) {
    this.messagesApi = messagesApi;
    this.messageApi = messageApi;
    this.messageSuppressionApi = messageSuppressionApi;
    this.streamsApi = streamsApi;
    this.podApi = podApi;
    this.attachmentsApi = attachmentsApi;
    this.authSession = null;
    this.templateEngine = templateEngine;
    this.defaultApi = defaultApi;
    this.senderOverride = null;
    this.retrieverOverride = null;
    this.retryBuilder = RetryWithRecoveryBuilder.copyWithoutRecoveryStrategies(retryBuilder);
  }

  @Override
  public OboMessageService obo(AuthSession oboSession) {
    return new MessageService(messagesApi, messageApi, messageSuppressionApi, streamsApi, podApi, attachmentsApi,
        defaultApi, oboSession, templateEngine, retryBuilder, senderOverride, retrieverOverride);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public TemplateEngine templates() {
    return this.templateEngine;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V4Message> listMessages(V4Stream stream, Instant since,
      PaginationAttribute pagination) {
    return listMessages(stream.getStreamId(), since, pagination);
  }

  @Override
  public List<V4Message> listMessages(V4Stream stream, Instant since, Instant until,
      PaginationAttribute pagination) {
    return listMessages(stream.getStreamId(), since, until, pagination);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V4Message> listMessages(V4Stream stream, Instant since) {
    return listMessages(stream.getStreamId(), since);
  }

  @Override
  public List<V4Message> listMessages(V4Stream stream, Instant since, Instant until) {
    return listMessages(stream.getStreamId(), since, until);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V4Message> listMessages(String streamId, Instant since,
      PaginationAttribute pagination) {
    return listMessages(streamId, since, null, pagination);
  }

  @Override
  public List<V4Message> listMessages(String streamId, Instant since, Instant until,
      PaginationAttribute pagination) {
    return doListMessages(streamId, since, until, pagination);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V4Message> listMessages(String streamId, Instant since) {
    return listMessages(streamId, since, (Instant) null);
  }

  @Override
  public List<V4Message> listMessages(String streamId, Instant since, Instant until) {
    return doListMessages(streamId, since, until, null);
  }

  private List<V4Message> doListMessages(String streamId, Instant since, @Nullable Instant until,
      @Nullable PaginationAttribute pagination) {
    if (retrieverOverride != null) {
      return executeAndRetry("getMessages", messageApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(
              () -> retrieverOverride.listMessages(authSession, streamId, since, until, pagination)));
    }
    return executeAndRetry("getMessages", messageApi.getApiClient().getBasePath(),
        () -> messagesApi.v4StreamSidMessageGet(toUrlSafeIdIfNeeded(streamId), getEpochMillis(since), getEpochMillis(until),
            pagination != null ? pagination.getSkip() : null,
            pagination != null ? pagination.getLimit() : null,
            authSession.getSessionToken(),
            authSession.getKeyManagerToken()));
  }

  /**
   * Searches for messages in the context of a specified user, given an argument-based query.
   *
   * @param query the search query arguments
   * @return the list of matching messages
   * @see <a href="https://developers.symphony.com/restapi/reference#?message-search-post">Message Search (using POST)</a>
   */
  public List<V4Message> searchMessages(MessageSearchQuery query) {
    return this.searchMessages(query, null);
  }

  /**
   * Searches for messages in the context of a specified user, given an argument-based query.
   *
   * @param query      The search query arguments
   * @param pagination The skip and limit for pagination. The maximum limit value is 1000;
   * @return the list of matching messages
   * @see <a href="https://developers.symphony.com/restapi/reference/message-search-post">Message Search (using POST)</a>
   */
  public List<V4Message> searchMessages(MessageSearchQuery query, @Nullable PaginationAttribute pagination) {
    return this.searchMessages(query, pagination, null);
  }

  /**
   * Searches for messages in the context of a specified user, given an argument-based query.
   *
   * @param query      The search query arguments
   * @param pagination The skip and limit for pagination. The maximum limit value is 1000.
   * @param sortDir    Sorting direction for response. Possible values are desc (default) and asc.
   * @return the list of matching messages
   * @see <a href="https://developers.symphony.com/restapi/reference/message-search-post">Message Search (using POST)</a>
   */
  public List<V4Message> searchMessages(MessageSearchQuery query, @Nullable PaginationAttribute pagination,
      @Nullable SortDir sortDir) {
    validateMessageSearchQuery(query);
    if (retrieverOverride != null) {
      return executeAndRetry("searchMessages", messageApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(() -> retrieverOverride.searchMessages(authSession, query, pagination, sortDir)));
    }
    return executeAndRetry("searchMessages", messageApi.getApiClient().getBasePath(),
        () -> messagesApi.v1MessageSearchPost(
            pagination != null ? pagination.getSkip() : null,
            pagination != null ? pagination.getLimit() : null,
            // 'scope' argument is not documented for POST search, but is for GET:
            // "Specifies against which connector to perform the search, either Symphony content or one connector.".
            // We will assume (for now) that it as no real usage.
            null,
            sortDir != null ? sortDir.name().toLowerCase() : null,
            null, // tier is not supported for now
            authSession.getSessionToken(), authSession.getKeyManagerToken(), query
            )
    );
  }

  private static void validateMessageSearchQuery(MessageSearchQuery query) {

    // checks streamType value among accepted ones
    if (query.getStreamType() != null && !equalsAny(query.getStreamType(), "CHAT", "IM", "MIM", "ROOM", "POST")) {
      String errorMsg = "Wrong stream type '" + query.getStreamType() +
          "'. Accepted values are: CHAT (1-1 instant messages and multi-party instant messages), "
          + "IM (1-1 instant message), MIM (multi-party instant message), ROOM or POST (user profile wall posts)";
      throw new IllegalArgumentException(errorMsg);
    }

    // text queries require streamId to be provided
    if (query.getText() != null && query.getStreamId() == null) {
      throw new IllegalArgumentException("Message text queries require a streamId to be provided.");
    }
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V4Message> searchMessagesSemantic(String query) {
    return searchMessagesSemantic(query, null, null);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V4Message> searchMessagesSemantic(String query, @Nullable PaginationAttribute pagination) {
    return searchMessagesSemantic(query, null, pagination);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V4Message> searchMessagesSemantic(String query, @Nullable String streamId,
      @Nullable PaginationAttribute pagination) {
    return searchMessagesSemantic(query, streamId, null, null, pagination);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V4Message> searchMessagesSemantic(String query, @Nullable String streamId, @Nullable Instant from,
      @Nullable Instant to, @Nullable PaginationAttribute pagination) {
    return searchMessagesSemantic(new SemanticSearchQuery()
        .text(query)
        .threadId(streamId)
        .fromDate(from != null ? from.toEpochMilli() : null)
        .toDate(to != null ? to.toEpochMilli() : null), pagination);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<V4Message> searchMessagesSemantic(SemanticSearchQuery query, @Nullable PaginationAttribute pagination) {
    validateSemanticSearchQuery(query);
    if (query.getThreadId() != null) {
      query.setThreadId(toUrlSafeIdIfNeeded(query.getThreadId()));
    }
    if (retrieverOverride != null) {
      return executeAndRetry("searchMessagesSemantic", messagesApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(
              () -> retrieverOverride.searchMessagesSemantic(authSession, query, pagination)));
    }
    return executeAndRetry("searchMessagesSemantic", messagesApi.getApiClient().getBasePath(),
        () -> messagesApi.v4MessageSearchSemanticPost(
            pagination != null ? pagination.getSkip() : null,
            pagination != null ? pagination.getLimit() : null,
            authSession.getSessionToken(), authSession.getKeyManagerToken(), query));
  }

  private static void validateSemanticSearchQuery(SemanticSearchQuery query) {
    if (query.getFromDate() != null && query.getToDate() != null && query.getFromDate() >= query.getToDate()) {
      throw new IllegalArgumentException("The 'from' date must be before the 'to' date.");
    }

    // advanced mode requires both weights to be provided, within [0, 100]
    if (query.getMode() == SemanticSearchQuery.ModeEnum.ADVANCED
        && (!isValidSemanticWeight(query.getSemanticWeight()) || !isValidSemanticWeight(query.getExactWeight()))) {
      throw new IllegalArgumentException(
          "Advanced mode requires semanticWeight and exactWeight to be provided, between 0 and 100.");
    }
  }

  private static boolean isValidSemanticWeight(@Nullable Integer weight) {
    return weight != null && weight >= 0 && weight <= 100;
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public V4ConversationBlocks searchConversationBlocks(SemanticSearchQuery query,
      @Nullable PaginationAttribute pagination) {
    validateSemanticSearchQuery(query);
    if (query.getThreadId() != null) {
      query.setThreadId(toUrlSafeIdIfNeeded(query.getThreadId()));
    }
    if (retrieverOverride != null) {
      return executeAndRetry("searchConversationBlocks", messagesApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(() -> retrieverOverride.searchConversationBlocks(authSession, query, pagination)));
    }
    return executeAndRetry("searchConversationBlocks", messagesApi.getApiClient().getBasePath(),
        () -> messagesApi.v4MessageSearchSemanticContextPost(
            pagination != null ? pagination.getSkip() : null,
            pagination != null ? pagination.getLimit() : null,
            authSession.getSessionToken(), authSession.getKeyManagerToken(), query));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public String searchConversationBlocksMarkdown(SemanticSearchQuery query, @Nullable PaginationAttribute pagination) {
    validateSemanticSearchQuery(query);
    if (query.getThreadId() != null) {
      query.setThreadId(toUrlSafeIdIfNeeded(query.getThreadId()));
    }
    if (retrieverOverride != null) {
      return executeAndRetry("searchConversationBlocksMarkdown", messagesApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(
              () -> retrieverOverride.searchConversationBlocksMarkdown(authSession, query, pagination)));
    }
    return executeAndRetry("searchConversationBlocksMarkdown", messagesApi.getApiClient().getBasePath(),
        () -> messagesApi.v4MessageSearchSemanticContextMarkdownPost(
            pagination != null ? pagination.getSkip() : null,
            pagination != null ? pagination.getLimit() : null,
            authSession.getSessionToken(), authSession.getKeyManagerToken(), query));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public V4Message send(V4Stream stream, String message) {
    return send(stream.getStreamId(), message);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public V4Message send(String streamId, String message) {
    return this.send(toUrlSafeIdIfNeeded(streamId), Message.builder().content(message).build());
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public V4Message send(V4Stream stream, Message message) {
    return this.send(stream.getStreamId(), message);
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public V4Message send(String streamId, Message message) {
    if (senderOverride != null) {
      return this.executeAndRetry("send", messagesApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(() -> senderOverride.send(authSession, streamId, message)));
    }
    return this.executeAndRetry("send", messagesApi.getApiClient().getBasePath(),
        () -> this.doSendMessage(streamId, message));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<String> getAttachmentTypes() {
    return executeAndRetry("getAttachmentTypes", podApi.getApiClient().getBasePath(),
        () -> podApi.v1FilesAllowedTypesGet(authSession.getSessionToken()));
  }

  /**
   * Update an existing message. The existing message must be a valid social message, that has not been deleted.
   *
   * @param messageToUpdate the message to be updated
   * @param content the update content (attachments and previews are supported only starting from SBE v24.1)
   * @return a {@link V4Message} object containing the details of the sent message
   * @see <a href="https://developers.symphony.com/restapi/reference#update-message-v4">Create Update v4</a>
   */
  @Override
  @API(status = API.Status.EXPERIMENTAL)
  public V4Message update(V4Message messageToUpdate, Message content) {
    return this.update(messageToUpdate.getStream().getStreamId(), messageToUpdate.getMessageId(), content);
  }

  /**
   * Update an existing message. The existing message must be a valid social message, that has not been deleted.
   *
   * @param streamId the ID of the stream where the message to be updated comes from
   * @param messageId the ID of the message to be updated
   * @param content the update content (attachments and previews are supported only starting from SBE v24.1)
   * @return a {@link V4Message} object containing the details of the sent message
   * @see <a href="https://developers.symphony.com/restapi/reference#update-message-v4">Create Update v4</a>
   */
  @Override
  @API(status = API.Status.EXPERIMENTAL)
  public V4Message update(String streamId, String messageId, Message content) {
    if (senderOverride != null) {
      return this.executeAndRetry("update", messagesApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(() -> senderOverride.update(authSession, streamId, messageId, content)));
    }
    return this.executeAndRetry("update", messagesApi.getApiClient().getBasePath(), () ->  {
      final String path = String.format(
          "/v4/stream/%s/message/%s/update",
          this.messagesApi.getApiClient().escapeString(toUrlSafeIdIfNeeded(streamId)),
          this.messagesApi.getApiClient().escapeString(toUrlSafeIdIfNeeded(messageId))
      );
      return doSendFormData(path, getForm(content), new TypeReference<V4Message>() {});
    });
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public V4MessageBlastResponse send(List<String> streamIds, Message message) {
    if (senderOverride != null) {
      return this.executeAndRetry("sendBlast", messagesApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(() -> senderOverride.blast(authSession, streamIds, message)));
    }
    return this.executeAndRetry("sendBlast", messagesApi.getApiClient().getBasePath(),
        () -> doSendBlast(streamIds, message));
  }

  /**
   * The generated {@link MessagesApi#v4StreamSidMessageCreatePost(String, String, String, String, String, String, File, File)}
   * does not allow to send multiple attachments as well as in-memory files, so we have to "manually" process this call.
   */
  private V4Message doSendMessage(String streamId, Message message) throws ApiException {
    final String path =
        "/v4/stream/" + this.messagesApi.getApiClient().escapeString(toUrlSafeIdIfNeeded(streamId)) + "/message/create";

    return doSendFormData(path, getForm(message), new TypeReference<V4Message>() {});
  }

  /**
   * The generated {@link MessagesApi#v4MessageBlastPost(String, List, String, String, String, String, File, File)}
   * does not allow to send multiple attachments as well as in-memory files, so we have to "manually" process this call.
   */
  private V4MessageBlastResponse doSendBlast(List<String> streamIds, Message message)
      throws ApiException {
    final Map<String, Object> form = getForm(message);
    form.put("sids", String.join(",", streamIds));

    return doSendFormData("/v4/message/blast", form, new TypeReference<V4MessageBlastResponse>() {});
  }

  private Map<String, Object> getForm(Message message) {
    final Map<String, Object> form = new HashMap<>();
    form.put("message", message.getContent());
    form.put("data", message.getData());
    form.put("version", message.getVersion());
    form.put("silent", message.getSilent());
    form.put("attachment", toApiClientBodyParts(message.getAttachments()));
    form.put("preview", toApiClientBodyParts(message.getPreviews()));
    return form;
  }

  private static ApiClientBodyPart[] toApiClientBodyParts(List<Attachment> attachments) {
    return attachments.stream()
        .map(a -> new ApiClientBodyPart(a.getContent(), a.getFilename(), a.getContentType()))
        .toArray(ApiClientBodyPart[]::new);
  }

  private <T> T doSendFormData(String path, Map<String, Object> form, TypeReference<T> typeReference)
      throws ApiException {
    final ApiClient apiClient = this.messagesApi.getApiClient();

    final Map<String, String> headers = new HashMap<>();
    headers.put("sessionToken", apiClient.parameterToString(this.authSession.getSessionToken()));
    headers.put("keyManagerToken", apiClient.parameterToString(this.authSession.getKeyManagerToken()));

    return apiClient.invokeAPI(
        path,
        "POST",
        emptyList(),
        null, // for 'multipart/form-data', body can be null
        headers,
        emptyMap(),
        form,
        apiClient.selectHeaderAccept("application/json"),
        apiClient.selectHeaderContentType("multipart/form-data"),
        new String[0],
        typeReference
    ).getData();
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public byte[] getAttachment(String streamId, String messageId, String attachmentId) {
    if (senderOverride != null) {
      return executeAndRetry("getAttachment", attachmentsApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(() -> senderOverride.getAttachment(authSession, streamId, messageId, attachmentId)));
    }
    return executeAndRetry("getAttachment", attachmentsApi.getApiClient().getBasePath(),
        () -> attachmentsApi.v1StreamSidAttachmentGet(toUrlSafeIdIfNeeded(streamId), attachmentId, messageId,
            authSession.getSessionToken(), authSession.getKeyManagerToken()));
  }

  /**
   * Imports a list of messages to Symphony
   *
   * @param messages the list of messages to be imported
   * @return the list of imported messages
   * @see <a href="https://developers.symphony.com/restapi/reference#import-message-v4">Import Message</a>
   */
  public List<V4ImportResponse> importMessages(List<V4ImportedMessage> messages) {
    if (senderOverride != null) {
      return executeAndRetry("importMessages", messagesApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(() -> senderOverride.importMessages(authSession, messages)));
    }
    return executeAndRetry("importMessages", messagesApi.getApiClient().getBasePath(),
        () -> messagesApi.v4MessageImportPost(authSession.getSessionToken(), authSession.getKeyManagerToken(),
            messages));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public MessageSuppressionResponse suppressMessage(String messageId) {
    if (senderOverride != null) {
      return executeAndRetry("suppressMessage", messageSuppressionApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(() -> senderOverride.suppressMessage(authSession, messageId)));
    }
    return executeAndRetry("suppressMessage", messageSuppressionApi.getApiClient().getBasePath(),
        () -> messageSuppressionApi.v1AdminMessagesuppressionIdSuppressPost(messageId, authSession.getSessionToken()));
  }

  /**
   * Get the status of a particular message, i.e the list of users who the message was sent to, delivered to
   * and the list of users who read the message.
   *
   * @param messageId the ID of the message to be checked
   * @return a {@link MessageStatus} instance
   * @see <a href="https://developers.symphony.com/restapi/reference#message-status">Message Status</a>
   */
  public MessageStatus getMessageStatus(String messageId) {
    return executeAndRetry("getMessageStatus", messageApi.getApiClient().getBasePath(),
        () -> messageApi.v1MessageMidStatusGet(toUrlSafeIdIfNeeded(messageId), authSession.getSessionToken()));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public V4Message getMessage(String messageId) {
    if (retrieverOverride != null) {
      return executeAndRetry("getMessage", messagesApi.getApiClient().getBasePath(),
          () -> wrapOverrideException(() -> retrieverOverride.getMessage(authSession, messageId)));
    }
    return executeAndRetry("getMessage", messagesApi.getApiClient().getBasePath(),
        () -> messagesApi.v1MessageIdGet(authSession.getSessionToken(), authSession.getKeyManagerToken(),
            toUrlSafeIdIfNeeded(messageId)));
  }

  /**
   * {@inheritDoc}
   */
  @Override
  public List<StreamAttachmentItem> listAttachments(String streamId, @Nullable Instant since,
      @Nullable Instant to, @Nullable Integer limit, @Nullable AttachmentSort sort) {
    final String sortDir = sort == null ? AttachmentSort.ASC.name() : sort.name();

    return executeAndRetry("listAttachments", streamsApi.getApiClient().getBasePath(),
        () -> streamsApi.v1StreamsSidAttachmentsGet(toUrlSafeIdIfNeeded(streamId),
            getEpochMillis(since), getEpochMillis(to), limit, sortDir, authSession.getSessionToken()));
  }

  /**
   * Fetches receipts details from a specific message.
   *
   * @param messageId the ID of the message to get receipt details from.
   * @return a {@link MessageReceiptDetailResponse} object holding all receipt information.
   * @see <a href="https://developers.symphony.com/restapi/reference#list-message-receipts">List Message Receipts</a>
   */
  public MessageReceiptDetailResponse listMessageReceipts(String messageId) {
    return executeAndRetry("listMessageReceipts", defaultApi.getApiClient().getBasePath(), () ->
        defaultApi.v1AdminMessagesMessageIdReceiptsGet(authSession.getSessionToken(), toUrlSafeIdIfNeeded(messageId), null,
            null));
  }

  /**
   * Gets the message metadata relationship.
   * This API allows users to track the relationship between a message and all the forwards and replies of that message.
   *
   * @param messageId the ID of the message to get relationships from.
   * @return a {@link MessageMetadataResponse} object holding information about the current message relationships
   * (parent, replies, forwards and form replies).
   * @see <a href="https://developers.symphony.com/restapi/reference#message-metadata-relationship">Message Metadata</a>
   */
  public MessageMetadataResponse getMessageRelationships(String messageId) {
    return executeAndRetry("getMessageRelationships", defaultApi.getApiClient().getBasePath(),
        () -> defaultApi.v1AdminMessagesMessageIdMetadataRelationshipsGet(
            authSession.getSessionToken(), ApiUtils.getUserAgent(), toUrlSafeIdIfNeeded(messageId)));
  }

  private static Long getEpochMillis(Instant instant) {
    return instant == null ? null : instant.toEpochMilli();
  }

  private <T> T executeAndRetry(String name, String address, SupplierWithApiException<T> supplier) {
    checkAuthSession(authSession);
    return RetryWithRecovery.executeAndRetry(retryBuilder, name, address, supplier);
  }

  @FunctionalInterface
  private interface OverrideCall<T> {
    T call() throws Exception;
  }

  private <T> T wrapOverrideException(OverrideCall<T> call) throws ApiException {
    try {
      return call.call();
    } catch (ApiException e) {
      checkInterruptionAndThrow(e, "Message override execution was interrupted");
      throw e;
    } catch (Exception e) {
      checkInterruptionAndThrow(e, "Message override execution was interrupted");
      throw new BdkExtensionException("Message override threw an unexpected exception", e);
    }
  }
}
