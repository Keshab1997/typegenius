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
}
