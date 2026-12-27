import '../settings/settings_model.dart';
import 'ai_actions.dart';
import 'ai_key_hub_client.dart';

/// Provider-agnostic writing service used by the AI Magic panel and the
/// Flutter settings "test" action. Swap the implementation to change
/// providers without touching keyboard UI.
abstract class AiWritingService {
  Future<AiChatResult> rewrite(
    AiAction action,
    String input, {
    required AppLanguage targetLanguage,
  });

  /// Releases resources held by the service. Optional so existing
  /// implementations stay source-compatible; the hub implementation closes
  /// the client it owns.
  void close() {}
}

/// AI Key Hub implementation backed by [AiKeyHubClient].
class AiKeyHubWritingService implements AiWritingService {
  AiKeyHubWritingService(this._client);

  final AiKeyHubClient _client;

  @override
  Future<AiChatResult> rewrite(
    AiAction action,
    String input, {
    required AppLanguage targetLanguage,
  }) async {
    if (_client.isClosed) {
      throw const AiHubException(
        code: 'CLIENT_CLOSED',
        message: 'AI Hub client is closed.',
      );
    }
    // buildAiMessages throws ArgumentError on empty input before any request
    // is built, so an empty rewrite never reaches the hub.
    final messages = buildAiMessages(
      action,
      input,
      targetLanguage: targetLanguage,
    );
    try {
      return await _client.complete(
        messages: messages,
        feature: action.feature,
        temperature: 0.35,
        maxTokens: action.maxTokensFor(input),
        eco: true,
      );
    } on AiHubException {
      // Already sanitized by the client (no token, no user text).
      rethrow;
    } catch (e) {
      // Never let a raw exception escape with request details attached.
      throw AiHubException(
        code: 'NETWORK_ERROR',
        message: 'AI write request failed.',
      );
    }
  }

  @override
  void close() => _client.close();
}
