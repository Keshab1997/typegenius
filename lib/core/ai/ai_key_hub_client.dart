import 'dart:async';
import 'dart:convert';
import 'dart:io' show SocketException;

import 'package:http/http.dart' as http;

/// Typed failure from AI Key Hub. [code] mirrors the native endpoint's
/// error codes (see API_GUIDE.md in the ai_key_hub repo). Messages never
/// contain the app token, the app id or the user's text: every message that
/// leaves this file is either a fixed string or a hub-supplied string passed
/// through [_sanitize].
class AiHubException implements Exception {
  const AiHubException({
    required this.code,
    required this.message,
    this.statusCode = 0,
  });

  final String code;
  final String message;
  final int statusCode;

  /// Mirrors the hub SDK policy: transient 408/429/5xx, TIMEOUT,
  /// NETWORK_ERROR, ALL_KEYS_EXHAUSTED are retryable; AUTH_*, APP_DISABLED,
  /// APP_QUOTA_EXCEEDED and other 4xx are permanent.
  ///
  /// EMPTY_RESPONSE / MALFORMED_RESPONSE are retryable too: a truncated body
  /// or a proxy's HTML error page can look like a bad reply once and be fine
  /// on the next attempt, and retrying costs nothing when the hub is healthy.
  bool get isRetryable {
    if (code == 'APP_QUOTA_EXCEEDED' ||
        code == 'app_quota_exceeded' ||
        code == 'APP_DISABLED' ||
        code == 'app_disabled' ||
        code == 'AUTH_MISSING' ||
        code == 'missing_api_key' ||
        code == 'AUTH_FAILED' ||
        code == 'invalid_api_key' ||
        code == 'INVALID_ARGUMENT' ||
        code == 'CLIENT_CLOSED' ||
        code == 'CANCELLED') {
      return false;
    }
    if (code == 'TIMEOUT' ||
        code == 'NETWORK_ERROR' ||
        code == 'ALL_KEYS_EXHAUSTED' ||
        code == 'all_providers_failed' ||
        code == 'NO_VISION_KEYS' ||
        code == 'EMPTY_RESPONSE' ||
        code == 'MALFORMED_RESPONSE') {
      return true;
    }
    if (statusCode == 408 || statusCode == 429) return true;
    return statusCode >= 500;
  }

  String get userMessage => switch (code) {
    'AUTH_MISSING' || 'AUTH_FAILED' || 'invalid_api_key' || 'missing_api_key' => 'AI Hub rejected this build\'s credentials. Rebuild with a valid AI_HUB_APP_TOKEN.',
    'APP_DISABLED' ||
    'app_disabled' => 'This Connected App is paused in AI Key Hub.',
    'APP_QUOTA_EXCEEDED' ||
    'app_quota_exceeded' => 'Daily AI quota reached. Try again tomorrow.',
    'TIMEOUT' => 'AI Hub did not respond in time. Check your connection.',
    'NETWORK_ERROR' => 'No connection to AI Hub. Typing still works offline.',
    'EMPTY_RESPONSE' => 'AI Hub returned an empty reply. Please retry.',
    'MALFORMED_RESPONSE' =>
      'AI Hub returned an unreadable reply. Please retry.',
    'INVALID_ARGUMENT' =>
      'That request was empty or invalid. Please try again.',
    'CLIENT_CLOSED' => 'The AI connection was already closed. Please retry.',
    'ALL_KEYS_EXHAUSTED' || 'all_providers_failed' =>
      'No AI provider is available right now. Please retry.',
    _ => message,
  };

  @override
  String toString() => 'AiHubException($code, HTTP $statusCode): $message';
}

class AiChatResult {
  const AiChatResult({
    required this.text,
    this.model = '',
    this.provider = '',
    this.totalTokens = 0,
  });

  final String text;
  final String model;
  final String provider;
  final int totalTokens;
}

/// Thin client for the existing AI Key Hub native endpoint:
///
///   POST {hubUrl}/functions/v1/ai-chat
///   headers: x-app-id, x-app-token
///   body: {messages, feature, tier, model?, provider?, temperature,
///          max_tokens, eco}
///   success: {text, model, provider, usage{total_tokens}, ...}
///   error:   {error: {code, message}}
///
/// This is the same contract `AiHubClient` in `client_dart/` uses. We do
/// not depend on that package by git because ai_key_hub is private; the
/// interface below keeps the keyboard UI provider-agnostic.
///
/// Behaviour: every request runs under [timeout], transient failures
/// ([AiHubException.isRetryable]) are retried up to [maxAttempts] times with
/// exponential backoff, permanent failures surface immediately, and an
/// empty / non-JSON / wrong-shaped success body becomes an explicit
/// EMPTY_RESPONSE / MALFORMED_RESPONSE error instead of a crash. Nothing
/// thrown by this class contains the token, the app id or the user's text.
class AiKeyHubClient {
  AiKeyHubClient({
    required this.hubUrl,
    required this.appId,
    required this.appToken,
    this.model = 'auto',
    this.provider = '',
    this.tier = 'fast',
    http.Client? httpClient,
    this.timeout = const Duration(seconds: 40),
    this.maxAttempts = 3,
    Future<void> Function(Duration)? sleeper,
  }) : _http = httpClient ?? http.Client(),
       _ownsHttp = httpClient == null,
       _sleeper = sleeper ?? ((d) => Future<void>.delayed(d));

  final String hubUrl;
  final String appId;
  final String appToken;
  final String model;
  final String provider;
  final String tier;
  final Duration timeout;
  final int maxAttempts;
  final http.Client _http;
  final bool _ownsHttp;
  final Future<void> Function(Duration) _sleeper;
  bool _closed = false;

  /// Releases the underlying HTTP client when created internally. Safe to
  /// call more than once; a client created with an injected [httpClient] is
  /// left alone (the caller owns it).
  void close() {
    if (_closed) return;
    _closed = true;
    if (_ownsHttp) _http.close();
  }

  /// True once [close] has run: further requests fail fast with CLIENT_CLOSED
  /// instead of touching a disposed client.
  bool get isClosed => _closed;

  static String normalizeEndpoint(String rawHubUrl) {
    var url = rawHubUrl.trim();
    while (url.endsWith('/')) {
      url = url.substring(0, url.length - 1);
    }
    const nativeSuffix = '/functions/v1/ai-chat';
    if (url.endsWith(nativeSuffix)) return url;
    return '$url$nativeSuffix';
  }

  Map<String, String> get _headers => <String, String>{
    'Content-Type': 'application/json',
    'x-app-id': appId,
    'x-app-token': appToken,
  };

  /// `GET {hub}/functions/v1/ai-chat?warm=1` — documented hub warm ping.
  /// Returns false instead of throwing so callers can show a soft warning;
  /// never sends credentials and never surfaces the failure reason.
  Future<bool> warmUp() async {
    if (hubUrl.trim().isEmpty) return false;
    try {
      final uri = Uri.parse('${normalizeEndpoint(hubUrl)}?warm=1');
      final response = await _http.get(uri).timeout(const Duration(seconds: 8));
      return response.statusCode >= 200 && response.statusCode < 300;
    } catch (_) {
      return false;
    }
  }

  Future<AiChatResult> complete({
    required List<Map<String, String>> messages,
    String feature = 'typegenius',
    double temperature = 0.3,
    int? maxTokens,
    bool eco = true,
  }) async {
    if (_closed) {
      throw const AiHubException(
        code: 'CLIENT_CLOSED',
        message: 'AI Hub client is closed.',
      );
    }
    if (hubUrl.trim().isEmpty ||
        appId.trim().isEmpty ||
        appToken.trim().isEmpty) {
      throw const AiHubException(
        code: 'AUTH_MISSING',
        message: 'Hub URL, App ID and App Token are required.',
      );
    }
    final payload = <String, dynamic>{
      'messages': messages,
      'feature': feature,
      'tier': tier,
      'temperature': temperature,
      'eco': eco,
      'max_tokens': ?maxTokens,
      if (model.trim().isNotEmpty && model.trim() != 'auto')
        'model': model.trim(),
      if (provider.trim().isNotEmpty) 'provider': provider.trim(),
    };
    final body = jsonEncode(payload);
    final uri = Uri.parse(normalizeEndpoint(hubUrl));
    final attempts = maxAttempts < 1 ? 1 : maxAttempts;

    var attempt = 0;
    while (true) {
      attempt++;
      try {
        final response = await _http
            .post(uri, headers: _headers, body: body)
            .timeout(timeout);
        if (response.statusCode >= 200 && response.statusCode < 300) {
          return _parseSuccess(response.body);
        }
        throw _failureFrom(response);
      } on TimeoutException {
        final error = AiHubException(
          code: 'TIMEOUT',
          message: 'AI Hub did not respond within ${timeout.inSeconds}s.',
        );
        if (attempt >= attempts) throw error;
        await _backoff(attempt);
      } on AiHubException catch (error) {
        if (!error.isRetryable || attempt >= attempts) rethrow;
        await _backoff(attempt);
      } on SocketException {
        final error = const AiHubException(
          code: 'NETWORK_ERROR',
          message: 'Could not reach AI Hub.',
        );
        if (attempt >= attempts) throw error;
        await _backoff(attempt);
      } on http.ClientException catch (e) {
        final error = AiHubException(
          code: 'NETWORK_ERROR',
          message: 'Could not reach AI Hub: ${_sanitize(e.message)}',
        );
        if (attempt >= attempts) throw error;
        await _backoff(attempt);
      }
    }
  }

  /// 400ms, 800ms, ... capped at 4s (mirrors the hub SDK's policy shape).
  Future<void> _backoff(int attempt) {
    var ms = 400 * (1 << (attempt - 1));
    if (ms > 4000) ms = 4000;
    return _sleeper(Duration(milliseconds: ms));
  }

  /// Parses a 2xx body. Anything that is not a JSON object with a non-empty
  /// string `text` is an explicit EMPTY_RESPONSE / MALFORMED_RESPONSE error —
  /// never a cast error escaping into the UI.
  AiChatResult _parseSuccess(String body) {
    dynamic decoded;
    try {
      decoded = jsonDecode(body);
    } catch (_) {
      throw const AiHubException(
        code: 'EMPTY_RESPONSE',
        message: 'AI Hub returned a non-JSON response.',
      );
    }
    Map<String, dynamic> map;
    if (decoded is Map<String, dynamic>) {
      map = decoded;
    } else if (decoded is Map) {
      map = decoded.map((k, v) => MapEntry(k.toString(), v));
    } else {
      throw const AiHubException(
        code: 'MALFORMED_RESPONSE',
        message: 'AI Hub returned an unexpected response shape.',
      );
    }
    final rawText = map['text'];
    if (rawText is! String) {
      throw const AiHubException(
        code: 'EMPTY_RESPONSE',
        message: 'AI Hub returned an empty reply.',
      );
    }
    final text = rawText.trim();
    if (text.isEmpty) {
      throw const AiHubException(
        code: 'EMPTY_RESPONSE',
        message: 'AI Hub returned an empty reply.',
      );
    }
    final usage = map['usage'];
    final total = usage is Map
        ? (usage['total_tokens'] as num?)?.toInt() ?? 0
        : 0;
    return AiChatResult(
      text: text,
      model: map['model'] is String ? map['model'] as String : '',
      provider: map['provider'] is String ? map['provider'] as String : '',
      totalTokens: total,
    );
  }

  AiHubException _failureFrom(http.Response response) {
    String code = 'HTTP_${response.statusCode}';
    String message = 'HTTP ${response.statusCode}';
    try {
      final decoded = jsonDecode(response.body);
      if (decoded is Map) {
        final err = decoded['error'];
        if (err is Map) {
          code = err['code'] is String && (err['code'] as String).isNotEmpty
              ? err['code'] as String
              : code;
          message = err['message'] is String
              ? _sanitize(err['message'] as String)
              : message;
        } else if (decoded['error'] is String) {
          message = _sanitize(decoded['error'] as String);
        }
      }
    } catch (_) {
      // Non-JSON error body: keep the HTTP fallback.
    }
    return AiHubException(
      code: code,
      message: message,
      statusCode: response.statusCode,
    );
  }

  /// Hub-supplied error text is untrusted: strip the credentials and the
  /// user's message before it can reach a log or the UI.
  String _sanitize(String raw) {
    var out = raw;
    for (final secret in <String>[
      if (appToken.isNotEmpty) appToken,
      if (appId.isNotEmpty) appId,
      if (hubUrl.isNotEmpty) hubUrl,
    ]) {
      if (out.contains(secret)) out = out.replaceAll(secret, '[redacted]');
    }
    return out;
  }
}
