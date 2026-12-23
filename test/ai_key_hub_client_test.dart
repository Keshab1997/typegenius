import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:typegenius/core/ai/ai_key_hub_client.dart';

void main() {
  group('AiKeyHubClient contract (mirrors client_dart AiHubClient)', () {
    test(
      'POSTs to /functions/v1/ai-chat with x-app-id/x-app-token headers',
      () async {
        late http.Request captured;
        final client = AiKeyHubClient(
          hubUrl: 'https://example.supabase.co/',
          appId: 'app-123',
          appToken: 'secret-token',
          model: 'hub/speed',
          tier: 'fast',
          sleeper: (_) async {},
          httpClient: MockClient((request) async {
            captured = request;
            return http.Response(
              jsonEncode(<String, dynamic>{
                'text': 'আমি আজ অফিসে যেতে পারব না।',
                'model': 'some-model',
                'provider': 'groq',
                'usage': <String, dynamic>{'total_tokens': 42},
              }),
              200,
              headers: <String, String>{'content-type': 'application/json'},
            );
          }),
        );

        final result = await client.complete(
          messages: const <Map<String, String>>[
            <String, String>{
              'role': 'user',
              'content': 'ami aj office jabo na',
            },
          ],
          feature: 'typegenius_translate',
          maxTokens: 256,
        );

        expect(result.text, 'আমি আজ অফিসে যেতে পারব না।');
        expect(result.model, 'some-model');
        expect(result.totalTokens, 42);
        expect(
          captured.url.toString(),
          'https://example.supabase.co/functions/v1/ai-chat',
        );
        expect(captured.headers['x-app-id'], 'app-123');
        expect(captured.headers['x-app-token'], 'secret-token');
        final body = jsonDecode(captured.body) as Map<String, dynamic>;
        expect(body['feature'], 'typegenius_translate');
        expect(body['tier'], 'fast');
        expect(body['model'], 'hub/speed');
        expect(body['max_tokens'], 256);
        expect(body['eco'], isTrue);
        expect(
          (body['messages'] as List).single['content'],
          'ami aj office jabo na',
        );
      },
    );

    test('normalizes a hub URL that already ends with the native path', () {
      expect(
        AiKeyHubClient.normalizeEndpoint(
          'https://x.supabase.co/functions/v1/ai-chat/',
        ),
        'https://x.supabase.co/functions/v1/ai-chat',
      );
    });

    test('missing credentials fail before any HTTP call', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: '',
        appId: '',
        appToken: '',
        sleeper: (_) async {},
        httpClient: MockClient((_) async {
          calls++;
          return http.Response('{}', 200);
        }),
      );
      await expectLater(
        client.complete(
          messages: const <Map<String, String>>[
            <String, String>{'role': 'user', 'content': 'hi'},
          ],
        ),
        throwsA(
          predicate<AiHubException>(
            (e) => e.code == 'AUTH_MISSING' && !e.isRetryable,
          ),
        ),
      );
      expect(calls, 0);
    });

    test('auth failure is permanent and never retried', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'wrong',
        sleeper: (_) async {},
        httpClient: MockClient((_) async {
          calls++;
          return http.Response(
            jsonEncode(<String, dynamic>{
              'error': <String, dynamic>{
                'code': 'AUTH_FAILED',
                'message': 'Unknown app or invalid token.',
              },
            }),
            401,
          );
        }),
      );
      await expectLater(
        client.complete(
          messages: const <Map<String, String>>[
            <String, String>{'role': 'user', 'content': 'hi'},
          ],
        ),
        throwsA(
          predicate<AiHubException>(
            (e) => e.code == 'AUTH_FAILED' && !e.isRetryable,
          ),
        ),
      );
      expect(calls, 1);
    });

    test('transient 503 is retried up to maxAttempts then surfaces', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        maxAttempts: 3,
        sleeper: (_) async {},
        httpClient: MockClient((_) async {
          calls++;
          return http.Response(
            jsonEncode(<String, dynamic>{
              'error': <String, dynamic>{
                'code': 'ALL_KEYS_EXHAUSTED',
                'message': 'pool empty',
              },
            }),
            503,
          );
        }),
      );
      await expectLater(
        client.complete(
          messages: const <Map<String, String>>[
            <String, String>{'role': 'user', 'content': 'hi'},
          ],
        ),
        throwsA(
          predicate<AiHubException>((e) => e.code == 'ALL_KEYS_EXHAUSTED'),
        ),
      );
      expect(calls, 3);
    });

    test('empty reply text is an explicit EMPTY_RESPONSE error', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        sleeper: (_) async {},
        httpClient: MockClient(
          (_) async =>
              http.Response(jsonEncode(<String, dynamic>{'text': '  '}), 200),
        ),
      );
      await expectLater(
        client.complete(
          messages: const <Map<String, String>>[
            <String, String>{'role': 'user', 'content': 'hi'},
          ],
        ),
        throwsA(predicate<AiHubException>((e) => e.code == 'EMPTY_RESPONSE')),
      );
    });

    test('exception text never contains the app token', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'top-secret-token',
        sleeper: (_) async {},
        httpClient: MockClient((_) async => http.Response('not json', 500)),
      );
      try {
        await client.complete(
          messages: const <Map<String, String>>[
            <String, String>{'role': 'user', 'content': 'hi'},
          ],
        );
        fail('should throw');
      } on AiHubException catch (e) {
        expect(e.toString(), isNot(contains('top-secret-token')));
      }
    });

    test('lowercase hub error aliases map retryability consistently', () {
      expect(
        const AiHubException(
          code: 'invalid_api_key',
          message: '',
          statusCode: 401,
        ).isRetryable,
        isFalse,
      );
      expect(
        const AiHubException(
          code: 'app_disabled',
          message: '',
          statusCode: 403,
        ).isRetryable,
        isFalse,
      );
      expect(
        const AiHubException(
          code: 'app_quota_exceeded',
          message: '',
          statusCode: 429,
        ).isRetryable,
        isFalse,
      );
      expect(
        const AiHubException(
          code: 'all_providers_failed',
          message: '',
          statusCode: 503,
        ).isRetryable,
        isTrue,
      );
    });
  });
}
