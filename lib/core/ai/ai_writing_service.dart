import 'dart:async';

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

  /// Guards a stream that is already in flight from continuing to emit after
  /// the caller cancels its subscription or closes the service. The client's
  /// retry policy stops at the first byte of a response, so cancellation can
  /// never be turned into an unsafe replay.
  var _activeStreamGeneration = 0;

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

  /// Streaming counterpart of [rewrite], backed by
  /// [AiKeyHubClient.completeStream].
  ///
  /// Uses the same message builder, feature, temperature, token budget and
  /// eco flag as [rewrite]; only the transport is different. Empty input fails
  /// with `ArgumentError` before any HTTP request, and a closed client fails
  /// with `CLIENT_CLOSED`. Every failure in flight is a sanitized
  /// [AiHubException] — never a raw cast/parser error and never text carrying
  /// the app token, app id or the user's input. Cancelling the subscription
  /// simply stops the stream: no retry is attempted.
  Stream<AiHubStreamEvent> rewriteStream(
    AiAction action,
    String input, {
    required AppLanguage targetLanguage,
  }) {
    if (_client.isClosed) {
      return Stream<AiHubStreamEvent>.error(
        const AiHubException(
          code: 'CLIENT_CLOSED',
          message: 'AI Hub client is closed.',
        ),
      );
    }
    // buildAiMessages throws ArgumentError on empty input before any request
    // is built, so an empty rewrite never reaches the hub.
    final messages = buildAiMessages(
      action,
      input,
      targetLanguage: targetLanguage,
    );
    final generation = ++_activeStreamGeneration;
    final controller = StreamController<AiHubStreamEvent>(sync: false);
    StreamSubscription<AiHubStreamEvent>? subscription;

    Future<void> start() async {
      if (controller.isClosed ||
          controller.isPaused ||
          generation != _activeStreamGeneration ||
          _client.isClosed) {
        await controller.close();
        return;
      }
      try {
        subscription = _client
            .completeStream(
              messages: messages,
              feature: action.feature,
              temperature: 0.35,
              maxTokens: action.maxTokensFor(input),
              eco: true,
            )
            .listen(
              (event) {
                if (generation != _activeStreamGeneration ||
                    controller.isClosed) {
                  return;
                }
                controller.add(event);
              },
              onError: (Object error, StackTrace stack) async {
                if (generation != _activeStreamGeneration ||
                    controller.isClosed) {
                  return;
                }
                controller.addError(_sanitizeError(error));
                await controller.close();
              },
              onDone: () {
                if (generation != _activeStreamGeneration ||
                    controller.isClosed) {
                  return;
                }
                controller.close();
              },
              cancelOnError: true,
            );
      } catch (error) {
        if (generation != _activeStreamGeneration || controller.isClosed) {
          return;
        }
        controller.addError(_sanitizeError(error));
        await controller.close();
      }
    }

    controller.onListen = start;
    controller.onCancel = () async {
      // Cancellation invalidates this generation so no in-flight event,
      // error or retry can ever reach a caller that stopped listening.
      if (generation == _activeStreamGeneration) _activeStreamGeneration++;
      await subscription?.cancel();
      subscription = null;
    };
    return controller.stream;
  }

  /// Only [AiHubException] leaves this service; everything else (including an
  /// unexpected parser or cast error) becomes a fixed, credential-free
  /// NETWORK_ERROR. `retryable: false` guarantees cancellation or a failure
  /// after the response started never advertises a replay that cannot happen.
  AiHubException _sanitizeError(Object error) {
    if (error is AiHubException) {
      if (!error.isRetryable) return error;
      return AiHubException(
        code: error.code,
        message: error.message,
        statusCode: error.statusCode,
        retryable: false,
      );
    }
    return const AiHubException(
      code: 'NETWORK_ERROR',
      message: 'AI write request failed.',
      retryable: false,
    );
  }

  @override
  void close() {
    // Invalidate any active stream before disposing the client.
    _activeStreamGeneration++;
    _client.close();
  }
}
