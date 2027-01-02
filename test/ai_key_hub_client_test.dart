import 'dart:convert';
import 'dart:io' show SocketException;

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:typegenius/core/ai/ai_key_hub_client.dart';

const List<Map<String, String>> _messages = <Map<String, String>>[
  <String, String>{'role': 'user', 'content': 'ami aj office jabo na'},
];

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
          messages: _messages,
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
        client.complete(messages: _messages),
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
        client.complete(messages: _messages),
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
        client.complete(messages: _messages),
        throwsA(
          predicate<AiHubException>((e) => e.code == 'ALL_KEYS_EXHAUSTED'),
        ),
      );
      expect(calls, 3);
    });

    test('transient 429 and 408 are retryable, 400 is permanent', () async {
      expect(
        const AiHubException(
          code: 'HTTP_429',
          message: '',
          statusCode: 429,
        ).isRetryable,
        isTrue,
      );
      expect(
        const AiHubException(
          code: 'HTTP_408',
          message: '',
          statusCode: 408,
        ).isRetryable,
        isTrue,
      );
      expect(
        const AiHubException(
          code: 'HTTP_400',
          message: '',
          statusCode: 400,
        ).isRetryable,
        isFalse,
      );
    });

    test('a timeout is retried then surfaces as TIMEOUT', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        timeout: const Duration(milliseconds: 20),
        maxAttempts: 2,
        sleeper: (_) async {},
        httpClient: MockClient((_) async {
          calls++;
          return Future<http.Response>.delayed(
            const Duration(milliseconds: 200),
            () => http.Response('{"text":"ok"}', 200),
          );
        }),
      );
      await expectLater(
        client.complete(messages: _messages),
        throwsA(
          predicate<AiHubException>(
            (e) => e.code == 'TIMEOUT' && e.isRetryable,
          ),
        ),
      );
      expect(calls, 2);
    });

    test('SocketException becomes NETWORK_ERROR and is retried', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        maxAttempts: 2,
        sleeper: (_) async {},
        httpClient: MockClient((_) async {
          calls++;
          throw const SocketException('Connection refused');
        }),
      );
      await expectLater(
        client.complete(messages: _messages),
        throwsA(
          predicate<AiHubException>(
            (e) =>
                e.code == 'NETWORK_ERROR' && !e.toString().contains('app-123'),
          ),
        ),
      );
      expect(calls, 2);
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
        client.complete(messages: _messages),
        throwsA(predicate<AiHubException>((e) => e.code == 'EMPTY_RESPONSE')),
      );
    });

    test('non-JSON 200 body is EMPTY_RESPONSE, not a crash', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        sleeper: (_) async {},
        httpClient: MockClient(
          (_) async => http.Response('<html>bad</html>', 200),
        ),
      );
      await expectLater(
        client.complete(messages: _messages),
        throwsA(predicate<AiHubException>((e) => e.code == 'EMPTY_RESPONSE')),
      );
    });

    test('non-string text is EMPTY_RESPONSE, never a cast error', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        sleeper: (_) async {},
        httpClient: MockClient(
          (_) async =>
              http.Response(jsonEncode(<String, dynamic>{'text': 7}), 200),
        ),
      );
      await expectLater(
        client.complete(messages: _messages),
        throwsA(predicate<AiHubException>((e) => e.code == 'EMPTY_RESPONSE')),
      );
    });

    test('array 200 body is MALFORMED_RESPONSE, never a cast error', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        sleeper: (_) async {},
        httpClient: MockClient((_) async => http.Response('[]', 200)),
      );
      await expectLater(
        client.complete(messages: _messages),
        throwsA(
          predicate<AiHubException>((e) => e.code == 'MALFORMED_RESPONSE'),
        ),
      );
    });

    test('empty body is EMPTY_RESPONSE', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        sleeper: (_) async {},
        httpClient: MockClient((_) async => http.Response('', 200)),
      );
      await expectLater(
        client.complete(messages: _messages),
        throwsA(predicate<AiHubException>((e) => e.code == 'EMPTY_RESPONSE')),
      );
    });

    test('retry succeeds when the hub recovers', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        maxAttempts: 3,
        sleeper: (_) async {},
        httpClient: MockClient((_) async {
          calls++;
          if (calls < 3) {
            return http.Response(
              jsonEncode(<String, dynamic>{
                'error': <String, dynamic>{
                  'code': 'TIMEOUT',
                  'message': 'slow',
                },
              }),
              503,
            );
          }
          return http.Response(
            jsonEncode(<String, dynamic>{'text': 'ok'}),
            200,
          );
        }),
      );
      final result = await client.complete(messages: _messages);
      expect(result.text, 'ok');
      expect(calls, 3);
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
        await client.complete(messages: _messages);
        fail('should throw');
      } on AiHubException catch (e) {
        expect(e.toString(), isNot(contains('top-secret-token')));
      }
    });

    test('hub error text has credentials redacted', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'top-secret-token',
        sleeper: (_) async {},
        httpClient: MockClient(
          (_) async => http.Response(
            jsonEncode(<String, dynamic>{
              'error': <String, dynamic>{
                'code': 'INTERNAL',
                'message': 'boom for top-secret-token',
              },
            }),
            500,
          ),
        ),
      );
      try {
        await client.complete(messages: _messages);
        fail('should throw');
      } on AiHubException catch (e) {
        expect(e.toString(), isNot(contains('top-secret-token')));
        expect(e.message, contains('[redacted]'));
      }
    });

    test('close() makes further requests fail fast', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        sleeper: (_) async {},
        httpClient: MockClient((_) async {
          calls++;
          return http.Response(
            jsonEncode(<String, dynamic>{'text': 'ok'}),
            200,
          );
        }),
      );
      expect(await client.complete(messages: _messages), isA<AiChatResult>());
      client.close();
      client.close(); // idempotent
      expect(client.isClosed, isTrue);
      await expectLater(
        client.complete(messages: _messages),
        throwsA(predicate<AiHubException>((e) => e.code == 'CLIENT_CLOSED')),
      );
      expect(calls, 1);
    });

    test('warmUp returns false on failure and never throws', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        httpClient: MockClient((_) async => http.Response('nope', 500)),
      );
      expect(await client.warmUp(), isFalse);
      expect(
        await AiKeyHubClient(
          hubUrl: ' ',
          appId: '',
          appToken: '',
          httpClient: MockClient((_) async => http.Response('ok', 200)),
        ).warmUp(),
        isFalse,
      );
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

  group('AiKeyHubClient streaming (opt-in SSE)', () {
    test('completeStream reuses the endpoint, headers and options with '
        'stream: true and emits meta/delta/done events', () async {
      late http.BaseRequest captured;
      late Map<String, dynamic> capturedBody;
      final sse =
          ': hub keep-alive\n'
          'event: meta\n'
          'data: {"model":"llama-3","provider":"groq"}\n'
          '\n'
          'event: delta\n'
          'data: {"text":"আমি "}\n'
          '\n'
          'event: delta\n'
          'data: {"text":"আজ"}\n'
          '\n'
          'event: done\n'
          'data: {"model":"llama-3","usage":{"total_tokens":17}}\n'
          '\n';
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co/',
        appId: 'app-123',
        appToken: 'secret-token',
        model: 'hub/speed',
        provider: 'groq',
        tier: 'balanced',
        sleeper: (_) async {},
        httpClient: MockClient.streaming((request, bodyStream) async {
          captured = request;
          final bytes = await bodyStream.toBytes();
          capturedBody = jsonDecode(utf8.decode(bytes)) as Map<String, dynamic>;
          return http.StreamedResponse(
            Stream<List<int>>.value(utf8.encode(sse)),
            200,
            headers: <String, String>{'content-type': 'text/event-stream'},
          );
        }),
      );

      final events = await client
          .completeStream(
            messages: _messages,
            feature: 'typegenius_translate',
            temperature: 0.7,
            maxTokens: 256,
          )
          .toList();

      expect(
        captured.url.toString(),
        'https://example.supabase.co/functions/v1/ai-chat',
      );
      expect(captured.headers['x-app-id'], 'app-123');
      expect(captured.headers['x-app-token'], 'secret-token');
      expect(captured.headers['content-type'], 'application/json');
      expect(captured.headers['accept'], 'text/event-stream');
      expect(capturedBody['stream'], isTrue);
      expect(capturedBody['feature'], 'typegenius_translate');
      expect(capturedBody['tier'], 'balanced');
      expect(capturedBody['model'], 'hub/speed');
      expect(capturedBody['provider'], 'groq');
      expect(capturedBody['max_tokens'], 256);
      expect(capturedBody['temperature'], 0.7);
      expect(capturedBody['eco'], isTrue);
      expect(
        (capturedBody['messages'] as List).single['content'],
        'ami aj office jabo na',
      );

      expect(events.length, 4);
      expect(events[0].isMeta, isTrue);
      expect(events[0].type, AiHubStreamEventType.meta);
      expect(events[0].model, 'llama-3');
      expect(events[0].provider, 'groq');
      expect(events[1].isDelta, isTrue);
      expect(events[1].text, 'আমি ');
      expect(events[2].text, 'আজ');
      expect(events[3].isDone, isTrue);
      expect(events[3].totalTokens, 17);
      expect(
        events.where((e) => e.isDelta).map((e) => e.text).join(),
        'আমি আজ',
      );
    });

    test('complete() never adds the stream flag', () async {
      late Map<String, dynamic> capturedBody;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        httpClient: MockClient((request) async {
          capturedBody = jsonDecode(request.body) as Map<String, dynamic>;
          return http.Response('{"text":"ok"}', 200);
        }),
      );
      expect((await client.complete(messages: _messages)).text, 'ok');
      expect(capturedBody.containsKey('stream'), isFalse);
    });

    test(
      'parses CRLF, comments, multi-line data and split UTF-8 chunks',
      () async {
        final sse =
            ': ping\r\n'
            'event: delta\r\n'
            'data: নম\r\n'
            'data: স্কার\r\n'
            '\r\n'
            'event: done\r\n'
            'data: [DONE]\r\n'
            '\r\n';
        final bytes = utf8.encode(sse);
        final chunks = <List<int>>[
          bytes.sublist(0, 7), // cuts a Bengali code point in half
          bytes.sublist(7, 23), // cuts a CRLF pair in half
          bytes.sublist(23, 41),
          bytes.sublist(41),
        ];
        final client = AiKeyHubClient(
          hubUrl: 'https://example.supabase.co',
          appId: 'app-123',
          appToken: 'tok',
          httpClient: MockClient.streaming((request, bodyStream) async {
            await bodyStream.toBytes();
            return http.StreamedResponse(
              Stream<List<int>>.fromIterable(chunks),
              200,
            );
          }),
        );

        final events = await client
            .completeStream(messages: _messages)
            .toList();
        expect(events.length, 2);
        expect(events[0].type, AiHubStreamEventType.delta);
        expect(events[0].text, 'নম\nস্কার');
        expect(events[1].type, AiHubStreamEventType.done);
      },
    );

    test('hub error event is a sanitized, non-retryable AiHubException', () async {
      var calls = 0;
      final sse =
          'event: meta\n'
          'data: {"model":"llama-3"}\n'
          '\n'
          'event: error\n'
          'data: {"error":{"code":"ALL_KEYS_EXHAUSTED",'
          '"message":"boom for top-secret-token and ami aj office jabo na"}}\n'
          '\n';
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'top-secret-token',
        httpClient: MockClient.streaming((request, bodyStream) async {
          calls++;
          await bodyStream.toBytes();
          return http.StreamedResponse(
            Stream<List<int>>.value(utf8.encode(sse)),
            200,
          );
        }),
      );

      try {
        await client.completeStream(messages: _messages).toList();
        fail('should throw');
      } on AiHubException catch (e) {
        expect(e.code, 'ALL_KEYS_EXHAUSTED');
        expect(e.isRetryable, isFalse);
        expect(e.message, contains('[redacted]'));
        expect(e.toString(), isNot(contains('top-secret-token')));
        expect(e.toString(), isNot(contains('app-123')));
        expect(e.toString(), isNot(contains('ami aj office jabo na')));
        expect(e.toString(), isNot(contains('example.supabase.co')));
      }
      expect(calls, 1);
    });

    test(
      'malformed frames surface as MALFORMED_RESPONSE, never a cast error',
      () async {
        final frames = <String>[
          'event: delta\ndata: {"text":{"nested":true}}\n\n',
          'event: meta\ndata: {not json\n\n',
          'event: done\ndata: {"usage":{"total_tokens":"many"}}\n\n',
        ];
        for (final frame in frames) {
          final client = AiKeyHubClient(
            hubUrl: 'https://example.supabase.co',
            appId: 'app-123',
            appToken: 'top-secret-token',
            httpClient: MockClient.streaming((request, bodyStream) async {
              await bodyStream.toBytes();
              return http.StreamedResponse(
                Stream<List<int>>.value(utf8.encode(frame)),
                200,
              );
            }),
          );
          if (frame.contains('"many"')) {
            // Wrong-shaped optional usage is ignored, not mis-cast.
            final events = await client
                .completeStream(messages: _messages)
                .toList();
            expect(events.single.totalTokens, 0);
            continue;
          }
          try {
            await client.completeStream(messages: _messages).toList();
            fail('should throw');
          } on AiHubException catch (e) {
            expect(e.code, 'MALFORMED_RESPONSE');
            expect(e.isRetryable, isFalse);
            expect(e.toString(), isNot(contains('top-secret-token')));
          }
        }
      },
    );

    test('invalid UTF-8 bytes become a sanitized MALFORMED_RESPONSE', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        httpClient: MockClient.streaming((request, bodyStream) async {
          await bodyStream.toBytes();
          return http.StreamedResponse(
            Stream<List<int>>.value(<int>[0xff, 0xfe, 0x0a]),
            200,
          );
        }),
      );
      await expectLater(
        client.completeStream(messages: _messages).toList(),
        throwsA(
          predicate<AiHubException>(
            (e) => e.code == 'MALFORMED_RESPONSE' && !e.isRetryable,
          ),
        ),
      );
    });

    test('an empty stream is EMPTY_RESPONSE and cannot be replayed', () async {
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        httpClient: MockClient.streaming((request, bodyStream) async {
          await bodyStream.toBytes();
          return http.StreamedResponse(
            Stream<List<int>>.value(utf8.encode(': only a comment\n\n')),
            200,
          );
        }),
      );
      await expectLater(
        client.completeStream(messages: _messages).toList(),
        throwsA(
          predicate<AiHubException>(
            (e) => e.code == 'EMPTY_RESPONSE' && !e.isRetryable,
          ),
        ),
      );
    });

    test('a transient failure before the response starts is retried', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        maxAttempts: 3,
        sleeper: (_) async {},
        httpClient: MockClient.streaming((request, bodyStream) async {
          calls++;
          await bodyStream.toBytes();
          if (calls == 1) {
            return http.StreamedResponse(
              Stream<List<int>>.value(
                utf8.encode(
                  jsonEncode(<String, dynamic>{
                    'error': <String, dynamic>{
                      'code': 'ALL_KEYS_EXHAUSTED',
                      'message': 'pool empty',
                    },
                  }),
                ),
              ),
              503,
            );
          }
          return http.StreamedResponse(
            Stream<List<int>>.value(
              utf8.encode(
                'event: done\ndata: {"usage":{"total_tokens":3}}\n\n',
              ),
            ),
            200,
          );
        }),
      );
      final events = await client.completeStream(messages: _messages).toList();
      expect(events.single.isDone, isTrue);
      expect(events.single.totalTokens, 3);
      expect(calls, 2);
    });

    test('a failure after the first event never claims a retry', () async {
      var calls = 0;
      Stream<List<int>> body() async* {
        yield utf8.encode('event: delta\ndata: {"text":"partial"}\n\n');
        throw const SocketException('reset: top-secret-token');
      }

      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'top-secret-token',
        maxAttempts: 3,
        sleeper: (_) async {},
        httpClient: MockClient.streaming((request, bodyStream) async {
          calls++;
          await bodyStream.toBytes();
          return http.StreamedResponse(body(), 200);
        }),
      );
      try {
        await client.completeStream(messages: _messages).toList();
        fail('should throw');
      } on AiHubException catch (e) {
        expect(e.code, 'NETWORK_ERROR');
        expect(e.isRetryable, isFalse);
        expect(e.toString(), isNot(contains('top-secret-token')));
      }
      expect(calls, 1);
    });

    test('a stalled stream surfaces TIMEOUT and is not replayed', () async {
      var calls = 0;
      Stream<List<int>> body() async* {
        yield utf8.encode('event: delta\ndata: {"text":"partial"}\n\n');
        await Future<void>.delayed(const Duration(milliseconds: 200));
        yield utf8.encode('event: done\ndata: {}\n\n');
      }

      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        timeout: const Duration(milliseconds: 30),
        maxAttempts: 3,
        sleeper: (_) async {},
        httpClient: MockClient.streaming((request, bodyStream) async {
          calls++;
          await bodyStream.toBytes();
          return http.StreamedResponse(body(), 200);
        }),
      );
      await expectLater(
        client.completeStream(messages: _messages).toList(),
        throwsA(
          predicate<AiHubException>(
            (e) => e.code == 'TIMEOUT' && !e.isRetryable,
          ),
        ),
      );
      expect(calls, 1);
    });

    test('close() still fails fast for streaming', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'tok',
        httpClient: MockClient.streaming((request, bodyStream) async {
          calls++;
          await bodyStream.toBytes();
          return http.StreamedResponse(
            Stream<List<int>>.value(utf8.encode('event: done\ndata: {}\n\n')),
            200,
          );
        }),
      );
      client.close();
      await expectLater(
        client.completeStream(messages: _messages).toList(),
        throwsA(predicate<AiHubException>((e) => e.code == 'CLIENT_CLOSED')),
      );
      expect(calls, 0);
    });
  });
}
