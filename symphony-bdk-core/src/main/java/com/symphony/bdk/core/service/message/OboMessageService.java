package com.symphony.bdk.core.service.message;

import com.symphony.bdk.core.service.message.model.Message;
import com.symphony.bdk.core.service.pagination.model.PaginationAttribute;
import com.symphony.bdk.core.service.stream.constant.AttachmentSort;
import com.symphony.bdk.gen.api.model.MessageSuppressionResponse;
import com.symphony.bdk.gen.api.model.SemanticSearchQuery;
import com.symphony.bdk.gen.api.model.V4ConversationBlocks;
import com.symphony.bdk.gen.api.model.StreamAttachmentItem;
import com.symphony.bdk.gen.api.model.V4Message;
import com.symphony.bdk.gen.api.model.V4MessageBlastResponse;
import com.symphony.bdk.gen.api.model.V4Stream;
import com.symphony.bdk.template.api.TemplateEngine;

import org.apiguardian.api.API;
import org.jspecify.annotations.Nullable;

import java.time.Instant;
import java.util.List;

/**
 * Service interface exposing OBO-enabled endpoints to manage messages.
 *
 * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Message API</a>
 */
@API(status = API.Status.STABLE)
public interface OboMessageService {

  /**
   * Returns the {@link TemplateEngine} that can be used to load templates from classpath or file system.
   *
   * @return the template engine
   */
  TemplateEngine templates();

  /**
   * Get messages from an existing stream. Additionally returns any attachments associated with the message.
   *
   * @param stream     the stream where to look for messages
   * @param since      instant of the earliest possible date of the first message returned.
   * @param pagination The skip and limit for pagination.
   * @return the list of matching messages in the stream.
   * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Messages</a>
   */
  List<V4Message> listMessages(V4Stream stream, Instant since, PaginationAttribute pagination);

  /**
   * Get messages from an existing stream. Additionally returns any attachments associated with the message.
   *
   * @param stream     the stream where to look for messages
   * @param since      instant of the earliest possible date of the first message returned.
   * @param until      instant of the last possible date of the last message returned.
   * @param pagination The skip and limit for pagination.
   * @return the list of matching messages in the stream.
   * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Messages</a>
   */
  List<V4Message> listMessages(V4Stream stream, Instant since, Instant until, PaginationAttribute pagination);

  /**
   * Get messages from an existing stream with default limit equals 50.
   * Additionally returns any attachments associated with the message.
   *
   * @param stream the stream where to look for messages
   * @param since  instant of the earliest possible date of the first message returned.
   * @return the list of matching messages in the stream.
   * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Messages</a>
   */
  List<V4Message> listMessages(V4Stream stream, Instant since);

  /**
   * Get messages from an existing stream with default limit equals 50.
   * Additionally returns any attachments associated with the message.
   *
   * @param stream the stream where to look for messages
   * @param since  instant of the earliest possible date of the first message returned.
   * @param until  instant of the last possible date of the last message returned.
   * @return the list of matching messages in the stream.
   * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Messages</a>
   */
  List<V4Message> listMessages(V4Stream stream, Instant since, Instant until);

  /**
   * Get messages from an existing stream. Additionally returns any attachments associated with the message.
   *
   * @param streamId   the streamID where to look for messages
   * @param since      instant of the earliest possible date of the first message returned.
   * @param pagination The skip and limit for pagination.
   * @return the list of matching messages in the stream.
   * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Messages</a>
   */
  List<V4Message> listMessages(String streamId, Instant since, PaginationAttribute pagination);

  /**
   * Get messages from an existing stream. Additionally returns any attachments associated with the message.
   *
   * @param streamId   the streamID where to look for messages
   * @param since      instant of the earliest possible date of the first message returned.
   * @param until      instant of the last possible date of the last message returned.
   * @param pagination The skip and limit for pagination.
   * @return the list of matching messages in the stream.
   * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Messages</a>
   */
  List<V4Message> listMessages(String streamId, Instant since, Instant until, PaginationAttribute pagination);

  /**
   * Get messages from an existing stream with default limit equals 50.
   * Additionally returns any attachments associated with the message.
   *
   * @param streamId the streamID where to look for messages
   * @param since    instant of the earliest possible date of the first message returned.
   * @return the list of matching messages in the stream.
   * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Messages</a>
   */
  List<V4Message> listMessages(String streamId, Instant since);

  /**
   * Get messages from an existing stream with default limit equals 50.
   * Additionally returns any attachments associated with the message.
   *
   * @param streamId the streamID where to look for messages
   * @param since    instant of the earliest possible date of the first message returned.
   * @param until    instant of the last possible date of the last message returned.
   * @return the list of matching messages in the stream.
   * @see <a href="https://developers.symphony.com/restapi/reference/messages-v4">Messages</a>
   */
  List<V4Message> listMessages(String streamId, Instant since, Instant until);

  /**
   * Sends a message to the stream ID of the passed {@link V4Stream} object.
   *
   * @param stream  the stream to send the message to
   * @param message the MessageML content. Note: <code>&lt;messageML&gt;&lt;/messageML&gt;</code> is automatically appended if not set.
   * @return a {@link V4Message} object containing the details of the sent message
   * @see <a href="https://developers.symphony.com/restapi/reference/create-message-v4">Create Message v4</a>
   */
  V4Message send(V4Stream stream, String message);

  /**
   * Sends a message to the stream ID passed in parameter.
   *
   * @param streamId the ID of the stream to send the message to
   * @param message  the MessageML content. Note: <code>&lt;messageML&gt;&lt;/messageML&gt;</code> is automatically appended if not set.
   * @return a {@link V4Message} object containing the details of the sent message
   * @see <a href="https://developers.symphony.com/restapi/reference/create-message-v4">Create Message v4</a>
   */
  V4Message send(String streamId, String message);

  /**
   * Sends a message to the stream ID passed in parameter.
   *
   * @param stream  the stream to send the message to
   * @param message the message to send to the stream
   * @return a {@link V4Message} object containing the details of the sent message
   * @see <a href="https://developers.symphony.com/restapi/reference/create-message-v4">Create Message v4</a>
   */
  V4Message send(V4Stream stream, Message message);

  /**
   * Sends a message to the stream ID passed in parameter.
   *
   * @param streamId the ID of the stream to send the message to
   * @param message  the message to send to the stream
   * @return a {@link V4Message} object containing the details of the sent message
   * @see <a href="https://developers.symphony.com/restapi/reference/create-message-v4">Create Message v4</a>
   */
  V4Message send(String streamId, Message message);

  /**
   * Sends a message to multiple existing streams.
   *
   * @param streamIds the list of stream IDs to send the message to
   * @param message   the message to be sent
   * @return a {@link V4MessageBlastResponse} object containing the details of the sent messages
   * @see <a href="https://developers.symphony.com/restapi/reference/blast-message">Blast Message</a>
   */
  V4MessageBlastResponse send(List<String> streamIds, Message message);

  /**
   * Update an existing message. The existing message must be a valid social message, that has not been deleted.
   *
   * @param messageToUpdate the message to be updated
   * @param content the update content (attachments and previews are supported only starting from SBE v24.1)
   * @return a {@link V4Message} object containing the details of the sent message
   * @see <a href="https://developers.symphony.com/restapi/reference#update-message-v4">Create Update v4</a>
   */
  V4Message update(V4Message messageToUpdate, Message content);

  /**
   * Update an existing message. The existing message must be a valid social message, that has not been deleted.
   *
   * @param streamId  the ID of the stream where the message to be updated comes from
   * @param messageId the ID of the message to be updated
   * @param content the update content (attachments and previews are supported only starting from SBE v24.1)
   * @return a {@link V4Message} object containing the details of the sent message
   * @see <a href="https://developers.symphony.com/restapi/reference#update-message-v4">Create Update v4</a>
   */
  V4Message update(String streamId, String messageId, Message content);

  /**
   * Suppresses a users message based on the messageID pass in parameter.
   *
   * @param messageId the ID of the message to suppress
   * @return a {@link MessageSuppressionResponse} object containing the details of the suppressed message
   * @see <a href="https://developers.symphony.com/restapi/reference/suppress-message">Suppress Message</a>
   */
  MessageSuppressionResponse suppressMessage(String messageId);

  /**
   * Downloads the attachment body by the stream ID, message ID and attachment ID.
   *
   * @param streamId     the stream ID where to look for the attachment
   * @param messageId    the ID of the message containing the attachment
   * @param attachmentId the ID of the attachment
   * @return a byte array of attachment encoded in base 64
   * @see <a href="https://developers.symphony.com/restapi/reference#attachment">Attachment</a>
   */
  byte[] getAttachment(String streamId, String messageId, String attachmentId);

  /**
   * List attachments in a particular stream.
   *
   * @param streamId the stream ID where to look for the attachments
   * @param since    optional instant of the first required attachment.
   * @param to       optional instant of the last required attachment.
   * @param limit    maximum number of attachments to return. This optional value defaults to 50 and should be between 0 and 100.
   * @param sort     Attachment date sort direction : ASC or DESC (default to ASC)
   * @return the list of attachments in the stream.
   * @see <a href="https://developers.symphony.com/restapi/reference#list-attachments">List Attachments</a>
   */
  List<StreamAttachmentItem> listAttachments(String streamId, @Nullable Instant since, @Nullable Instant to,
      @Nullable Integer limit, @Nullable AttachmentSort sort);

  /**
   * Retrieves a list of supported file extensions for attachments.
   *
   * @return a list of String containing all allowed file extensions for attachments
   * @see <a href="https://developers.symphony.com/restapi/reference#attachment-types">Attachment Types</a>
   */
  List<String> getAttachmentTypes();

  /**
   * Retrieves the details of a message given its message ID.
   *
   * @param messageId the ID of the message to be retrieved
   * @return a {@link V4Message} containing the message's details, null if the message was not found
   * @see <a href="https://developers.symphony.com/restapi/reference#get-message-v1">Get Message v1</a>
   */
  V4Message getMessage(String messageId);

  /**
   * Searches for messages using a natural-language semantic query. Unlike the keyword based
   * {@code /v1/message/search} endpoint, the query is interpreted by meaning rather than matched as
   * {@code field:value} pairs.
   *
   * @param query the natural-language search query.
   * @return the list of matching messages.
   * @see <a href="https://developers.symphony.com/restapi/reference/semantic-search-messages">Semantic search messages</a>
   */
  List<V4Message> searchMessagesSemantic(String query);

  /**
   * Searches for messages using a natural-language semantic query. Unlike the keyword based
   * {@code /v1/message/search} endpoint, the query is interpreted by meaning rather than matched as
   * {@code field:value} pairs.
   *
   * @param query      the natural-language search query.
   * @param pagination the skip and limit for pagination.
   * @return the list of matching messages.
   * @see <a href="https://developers.symphony.com/restapi/reference/semantic-search-messages">Semantic search messages</a>
   */
  List<V4Message> searchMessagesSemantic(String query, @Nullable PaginationAttribute pagination);

  /**
   * Searches for messages using a natural-language semantic query. Unlike the keyword based
   * {@code /v1/message/search} endpoint, the query is interpreted by meaning rather than matched as
   * {@code field:value} pairs.
   *
   * @param query      the natural-language search query.
   * @param streamId   the stream to restrict the search to. If {@code null}, all accessible streams are searched.
   * @param pagination the skip and limit for pagination.
   * @return the list of matching messages.
   * @see <a href="https://developers.symphony.com/restapi/reference/semantic-search-messages">Semantic search messages</a>
   */
  List<V4Message> searchMessagesSemantic(String query, @Nullable String streamId,
      @Nullable PaginationAttribute pagination);

  /**
   * Searches for messages using a natural-language semantic query. Unlike the keyword based
   * {@code /v1/message/search} endpoint, the query is interpreted by meaning rather than matched as
   * {@code field:value} pairs.
   *
   * @param query      the natural-language search query.
   * @param streamId   the stream to restrict the search to. If {@code null}, all accessible streams are searched.
   * @param from       only messages sent on or after this instant are returned. If {@code null}, no lower bound.
   * @param to         only messages sent before this instant are returned. If {@code null}, no upper bound.
   * @param pagination the skip and limit for pagination.
   * @return the list of matching messages.
   * @throws IllegalArgumentException if {@code from} is not before {@code to}.
   * @see <a href="https://developers.symphony.com/restapi/reference/semantic-search-messages">Semantic search messages</a>
   */
  List<V4Message> searchMessagesSemantic(String query, @Nullable String streamId, @Nullable Instant from,
      @Nullable Instant to, @Nullable PaginationAttribute pagination);

  /**
   * Searches for messages using a natural-language semantic query. Unlike the keyword based
   * {@code /v1/message/search} endpoint, the query is interpreted by meaning rather than matched as
   * {@code field:value} pairs.
   *
   * <p>On top of the text and stream, the query can restrict the search to a time range
   * ({@code fromDate}/{@code toDate}, epoch milliseconds) and select the hybrid ranking {@code mode}. When
   * {@code mode} is {@code advanced}, both {@code semanticWeight} and {@code exactWeight} (0 to 100) must be set.
   * In any other mode, {@code semanticWeight} and {@code exactWeight} are ignored.
   *
   * @param query      the semantic search query.
   * @param pagination the skip and limit for pagination.
   * @return the list of matching messages.
   * @throws IllegalArgumentException if {@code fromDate} is not before {@code toDate}, or if {@code mode} is
   *                                  {@code advanced} and a weight is missing or out of range.
   * @see <a href="https://developers.symphony.com/restapi/reference/semantic-search-messages">Semantic search messages</a>
   */
  List<V4Message> searchMessagesSemantic(SemanticSearchQuery query, @Nullable PaginationAttribute pagination);

  /**
   * Runs the same search as {@link #searchMessagesSemantic(SemanticSearchQuery, PaginationAttribute)} and returns the
   * matching messages within their surrounding conversation, as conversation blocks. Each block belongs to a single
   * stream and contains the matching message(s) with the messages before and after them.
   *
   * @param query      the semantic search query, see {@link #searchMessagesSemantic(SemanticSearchQuery, PaginationAttribute)}.
   * @param pagination the skip and limit applied to the search results the blocks are built from.
   * @return the conversation blocks, with the number of search results they were built from.
   * @throws IllegalArgumentException if {@code fromDate} is not before {@code toDate}, or if {@code mode} is
   *                                  {@code advanced} and a weight is missing or out of range.
   */
  V4ConversationBlocks searchConversationBlocks(SemanticSearchQuery query, @Nullable PaginationAttribute pagination);

  /**
   * Runs semantic search as {@link #searchConversationBlocks(SemanticSearchQuery, PaginationAttribute)} and returns
   * the conversation blocks as a Markdown document instead of JSON: each block with its stream details, participants
   * and messages, the matching messages being marked as such.
   *
   * @param query      the semantic search query, see {@link #searchMessagesSemantic(SemanticSearchQuery, PaginationAttribute)}.
   * @param pagination the skip and limit applied to the search results the blocks are built from.
   * @return the conversation blocks formatted in Markdown.
   * @throws IllegalArgumentException if {@code fromDate} is not before {@code toDate}, or if {@code mode} is
   *                                  {@code advanced} and a weight is missing or out of range.
   */
  String searchConversationBlocksMarkdown(SemanticSearchQuery query, @Nullable PaginationAttribute pagination);
}
