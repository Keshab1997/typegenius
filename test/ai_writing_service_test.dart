import 'dart:convert';

import 'package:flutter_test/flutter_test.dart';
import 'package:http/http.dart' as http;
import 'package:http/testing.dart';
import 'package:typegenius/core/ai/ai_actions.dart';
import 'package:typegenius/core/ai/ai_key_hub_client.dart';
import 'package:typegenius/core/ai/ai_writing_service.dart';
import 'package:typegenius/core/settings/settings_model.dart';

void main() {
  group('AiKeyHubWritingService request mapping', () {
    test('maps action -> feature, temperature, eco and token budget', () async {
      late http.Request captured;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'secret-token',
        model: 'hub/speed',
        tier: 'fast',
        httpClient: MockClient((request) async {
          captured = request;
          return http.Response(
            jsonEncode(<String, dynamic>{'text': 'Fixed.'}),
            200,
          );
        }),
      );
      final service = AiKeyHubWritingService(client);

      final result = await service.rewrite(
        AiAction.fixGrammar,
        'i has a pen',
        targetLanguage: AppLanguage.english,
      );

      expect(result.text, 'Fixed.');
      expect(captured.url.path, '/functions/v1/ai-chat');
      expect(captured.headers['x-app-id'], 'app-123');
      expect(captured.headers['x-app-token'], 'secret-token');
      final body = jsonDecode(captured.body) as Map<String, dynamic>;
      expect(body['feature'], 'typegenius_fix_grammar');
      expect(body['temperature'], 0.35);
      expect(body['eco'], isTrue);
      expect(body['tier'], 'fast');
      expect(body['model'], 'hub/speed');
      expect(
        body['max_tokens'],
        AiAction.fixGrammar.maxTokensFor('i has a pen'),
      );
      final messages = body['messages'] as List<dynamic>;
      expect(messages, hasLength(2));
      expect(messages.first['role'], 'system');
      expect(
        messages.first['content'],
        contains('Fix grammar, spelling and punctuation'),
      );
      expect(messages.last['role'], 'user');
      expect(messages.last['content'], 'i has a pen');
    });

    test(
      'translate maps the action and the target language into the prompt',
      () async {
        late http.Request captured;
        final client = AiKeyHubClient(
          hubUrl: 'https://example.supabase.co',
          appId: 'app-123',
          appToken: 'secret-token',
          httpClient: MockClient((request) async {
            captured = request;
            return http.Response(
              jsonEncode(<String, dynamic>{'text': 'আমি আজ অফিসে যাব।'}),
              200,
              headers: <String, String>{'content-type': 'application/json'},
            );
          }),
        );
        final service = AiKeyHubWritingService(client);

        await service.rewrite(
          AiAction.translate,
          'ami aj office jabo',
          targetLanguage: AppLanguage.bengali,
        );

        final body = jsonDecode(captured.body) as Map<String, dynamic>;
        expect(body['feature'], 'typegenius_translate');
        final messages = body['messages'] as List<dynamic>;
        expect(messages.first['content'], contains('বাংলা'));
        expect(messages.last['content'], 'ami aj office jabo');
      },
    );

    test('input is trimmed before it is sent', () async {
      late http.Request captured;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'secret-token',
        httpClient: MockClient((request) async {
          captured = request;
          return http.Response(
            jsonEncode(<String, dynamic>{'text': 'ok'}),
            200,
          );
        }),
      );
      final service = AiKeyHubWritingService(client);

      await service.rewrite(
        AiAction.rewrite,
        '  hello there  ',
        targetLanguage: AppLanguage.english,
      );

      final body = jsonDecode(captured.body) as Map<String, dynamic>;
      expect(
        (body['messages'] as List<dynamic>).last['content'],
        'hello there',
      );
    });

    test('empty input fails before any HTTP call', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'secret-token',
        httpClient: MockClient((_) async {
          calls++;
          return http.Response(
            jsonEncode(<String, dynamic>{'text': 'ok'}),
            200,
          );
        }),
      );
      final service = AiKeyHubWritingService(client);

      await expectLater(
        service.rewrite(
          AiAction.improve,
          '   ',
          targetLanguage: AppLanguage.english,
        ),
        throwsArgumentError,
      );
      expect(calls, 0);
    });

    test(
      'hub failures surface without leaking the token or the input',
      () async {
        const secret = 'top-secret-token';
        final client = AiKeyHubClient(
          hubUrl: 'https://example.supabase.co',
          appId: 'app-123',
          appToken: secret,
          httpClient: MockClient(
            (_) async => http.Response(
              jsonEncode(<String, dynamic>{
                'error': <String, dynamic>{
                  'code': 'AUTH_FAILED',
                  'message': 'invalid $secret',
                },
              }),
              401,
            ),
          ),
        );
        final service = AiKeyHubWritingService(client);

        await expectLater(
          service.rewrite(
            AiAction.professional,
            'my private draft text',
            targetLanguage: AppLanguage.english,
          ),
          throwsA(
            predicate<AiHubException>((e) {
              final flat = '${e.code} ${e.message} ${e.userMessage} $e';
              return !flat.contains(secret) &&
                  !flat.contains('my private draft text');
            }),
          ),
        );
      },
    );

    test('close() releases the client and blocks further rewrites', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'secret-token',
        httpClient: MockClient((_) async {
          calls++;
          return http.Response(
            jsonEncode(<String, dynamic>{'text': 'ok'}),
            200,
          );
        }),
      );
      final service = AiKeyHubWritingService(client);
      await service.rewrite(
        AiAction.shorter,
        'a fairly long sentence',
        targetLanguage: AppLanguage.english,
      );
      expect(calls, 1);

      service.close();
      expect(client.isClosed, isTrue);
      await expectLater(
        service.rewrite(
          AiAction.shorter,
          'another sentence',
          targetLanguage: AppLanguage.english,
        ),
        throwsA(predicate<AiHubException>((e) => e.code == 'CLIENT_CLOSED')),
      );
      expect(calls, 1);
    });
  });

  group('AiKeyHubWritingService streaming', () {
    test(
      'maps the action to a streaming request and emits meta/delta/done',
      () async {
        late http.BaseRequest captured;
        late Map<String, dynamic> capturedBody;
        const sse =
            'event: meta\n'
            'data: {"model":"llama-3","provider":"groq"}\n'
            '\n'
            'event: delta\n'
            'data: {"text":"Fixed"}\n'
            '\n'
            'event: delta\n'
            'data: {"text":"."}\n'
            '\n'
            'event: done\n'
            'data: {"usage":{"total_tokens":9}}\n'
            '\n';
        final client = AiKeyHubClient(
          hubUrl: 'https://example.supabase.co',
          appId: 'app-123',
          appToken: 'secret-token',
          model: 'hub/speed',
          tier: 'fast',
          httpClient: MockClient.streaming((request, bodyStream) async {
            captured = request;
            capturedBody = jsonDecode(
              utf8.decode(await bodyStream.toBytes()),
            ) as Map<String, dynamic>;
            return http.StreamedResponse(
              Stream<List<int>>.value(utf8.encode(sse)),
              200,
              headers: <String, String>{'content-type': 'text/event-stream'},
            );
          }),
        );
        final service = AiKeyHubWritingService(client);

        final events = await service
            .rewriteStream(
              AiAction.fixGrammar,
              '  i has a pen  ',
              targetLanguage: AppLanguage.english,
            )
            .toList();

        expect(captured.url.path, '/functions/v1/ai-chat');
        expect(captured.headers['x-app-id'], 'app-123');
        expect(captured.headers['x-app-token'], 'secret-token');
        expect(capturedBody['stream'], isTrue);
        expect(capturedBody['feature'], 'typegenius_fix_grammar');
        expect(capturedBody['temperature'], 0.35);
        expect(capturedBody['eco'], isTrue);
        expect(capturedBody['tier'], 'fast');
        expect(capturedBody['model'], 'hub/speed');
        expect(
          capturedBody['max_tokens'],
          AiAction.fixGrammar.maxTokensFor('  i has a pen  '),
        );
        final messages = capturedBody['messages'] as List<dynamic>;
        expect(messages, hasLength(2));
        expect(messages.first['role'], 'system');
        expect(
          messages.first['content'],
          contains('Fix grammar, spelling and punctuation'),
        );
        expect(messages.last['role'], 'user');
        expect(messages.last['content'], 'i has a pen');

        expect(events.length, 4);
        expect(events[0].type, AiHubStreamEventType.meta);
        expect(events[0].model, 'llama-3');
        expect(events[0].provider, 'groq');
        expect(events[1].isDelta, isTrue);
        expect(events[1].text, 'Fixed');
        expect(events[2].text, '.');
        expect(events[3].isDone, isTrue);
        expect(events[3].totalTokens, 9);
        expect(
          events.where((e) => e.isDelta).map((e) => e.text).join(),
          'Fixed.',
        );
      },
    );

    test(
      'uses the action feature and target language in the streamed prompt',
      () async {
        late Map<String, dynamic> capturedBody;
        final client = AiKeyHubClient(
          hubUrl: 'https://example.supabase.co',
          appId: 'app-123',
          appToken: 'secret-token',
          httpClient: MockClient.streaming((request, bodyStream) async {
            capturedBody = jsonDecode(
              utf8.decode(await bodyStream.toBytes()),
            ) as Map<String, dynamic>;
            return http.StreamedResponse(
              Stream<List<int>>.value(
                utf8.encode('event: done\ndata: [DONE]\n\n'),
              ),
              200,
            );
          }),
        );
        final service = AiKeyHubWritingService(client);

        final events = await service
            .rewriteStream(
              AiAction.translate,
              'ami aj office jabo',
              targetLanguage: AppLanguage.bengali,
            )
            .toList();

        expect(events.single.isDone, isTrue);
        expect(capturedBody['feature'], 'typegenius_translate');
        final messages = capturedBody['messages'] as List<dynamic>;
        expect(messages.first['content'], contains('বাংলা'));
        expect(messages.last['content'], 'ami aj office jabo');
      },
    );

    test('empty input fails before any streaming HTTP call', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'secret-token',
        httpClient: MockClient.streaming((request, bodyStream) async {
          calls++;
          await bodyStream.toBytes();
          return http.StreamedResponse(
            Stream<List<int>>.value(utf8.encode('event: done\ndata: {}\n\n')),
            200,
          );
        }),
      );
      final service = AiKeyHubWritingService(client);

      expect(
        () => service.rewriteStream(
          AiAction.improve,
          '   ',
          targetLanguage: AppLanguage.english,
        ),
        throwsArgumentError,
      );
      expect(
        () => service.rewriteStream(
          AiAction.improve,
          '',
          targetLanguage: AppLanguage.english,
        ),
        throwsArgumentError,
      );
      expect(calls, 0);
    });

    test('hub error event is sanitized and cannot be retried', () async {
      const secret = 'top-secret-token';
      const privateInput = 'my private draft text';
      var calls = 0;
      final sse =
          'event: error\n'
          'data: {"error":{"code":"ALL_KEYS_EXHAUSTED",'
          '"message":"boom $secret app-123 $privateInput '
          'https://example.supabase.co"}}\n'
          '\n';
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: secret,
        maxAttempts: 3,
        sleeper: (_) async {},
        httpClient: MockClient.streaming((request, bodyStream) async {
          calls++;
          await bodyStream.toBytes();
          return http.StreamedResponse(
            Stream<List<int>>.value(utf8.encode(sse)),
            200,
          );
        }),
      );
      final service = AiKeyHubWritingService(client);

      await expectLater(
        service
            .rewriteStream(
              AiAction.professional,
              privateInput,
              targetLanguage: AppLanguage.english,
            )
            .toList(),
        throwsA(
          predicate<AiHubException>((e) {
            final flat = '${e.code} ${e.message} ${e.userMessage} $e';
            return e.code == 'ALL_KEYS_EXHAUSTED' &&
                !e.isRetryable &&
                !flat.contains(secret) &&
                !flat.contains('app-123') &&
                !flat.contains(privateInput) &&
                !flat.contains('example.supabase.co');
          }),
        ),
      );
      expect(calls, 1);
    });

    test('malformed frames surface as sanitized AiHubExceptions', () async {
      final frames = <String>[
        'event: delta\ndata: {"text":{"unexpected":true}}\n\n',
        'event: meta\ndata: {not json\n\n',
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
        final service = AiKeyHubWritingService(client);
        await expectLater(
          service
              .rewriteStream(
                AiAction.rewrite,
                'some text',
                targetLanguage: AppLanguage.english,
              )
              .toList(),
          throwsA(
            predicate<AiHubException>(
              (e) =>
                  e.code == 'MALFORMED_RESPONSE' &&
                  !e.isRetryable &&
                  !e.toString().contains('top-secret-token'),
            ),
          ),
        );
      }
    });

    test('close() blocks streaming with a sanitized CLIENT_CLOSED', () async {
      var calls = 0;
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'secret-token',
        httpClient: MockClient.streaming((request, bodyStream) async {
          calls++;
          await bodyStream.toBytes();
          return http.StreamedResponse(
            Stream<List<int>>.value(utf8.encode('event: done\ndata: {}\n\n')),
            200,
          );
        }),
      );
      final service = AiKeyHubWritingService(client);
      service.close();
      expect(client.isClosed, isTrue);

      await expectLater(
        service
            .rewriteStream(
              AiAction.shorter,
              'a fairly long sentence',
              targetLanguage: AppLanguage.english,
            )
            .toList(),
        throwsA(
          predicate<AiHubException>(
            (e) => e.code == 'CLIENT_CLOSED' && !e.isRetryable,
          ),
        ),
      );
      expect(calls, 0);
    });

    test('cancelling a stream stops it without a retry', () async {
      var calls = 0;
      var eventsSeen = 0;
      final sse =
          'event: delta\n'
          'data: {"text":"one"}\n'
          '\n'
          'event: delta\n'
          'data: {"text":"two"}\n'
          '\n'
          'event: done\n'
          'data: {}\n'
          '\n';
      final client = AiKeyHubClient(
        hubUrl: 'https://example.supabase.co',
        appId: 'app-123',
        appToken: 'secret-token',
        maxAttempts: 3,
        sleeper: (_) async {},
        httpClient: MockClient.streaming((request, bodyStream) async {
          calls++;
          await bodyStream.toBytes();
          return http.StreamedResponse(
            Stream<List<int>>.value(utf8.encode(sse)),
            200,
          );
        }),
      );
      final service = AiKeyHubWritingService(client);
      final subscription = service
          .rewriteStream(
            AiAction.longer,
            'short text',
            targetLanguage: AppLanguage.english,
          )
          .listen((_) => eventsSeen++);
      await subscription.cancel();
      await Future<void>.delayed(const Duration(milliseconds: 20));

      expect(eventsSeen, lessThan(2));
      expect(calls, lessThanOrEqualTo(1));
      // The client is still usable after a cancellation; no retry policy was
      // engaged by cancelling.
      expect(client.isClosed, isFalse);
    });
  });
}
