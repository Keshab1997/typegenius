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
  }) {
    return _client.complete(
      messages: buildAiMessages(action, input, targetLanguage: targetLanguage),
      feature: action.feature,
      temperature: 0.35,
      maxTokens: action.maxTokensFor(input),
      eco: true,
    );
  }
}
