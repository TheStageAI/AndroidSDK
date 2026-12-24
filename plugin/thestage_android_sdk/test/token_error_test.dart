import 'package:flutter/services.dart';
import 'package:flutter_test/flutter_test.dart';
import 'package:thestage_android_sdk/src/method_channels.dart';
import 'package:thestage_android_sdk/thestage_android_sdk.dart';

// The native side reports a TheStage API token failure as one of four
// codes; Dart turns each into a TokenException with its kind.
void main() {
  TestWidgetsFlutterBinding.ensureInitialized();
  const channel = MethodChannel(MethodChannels.main);
  final messenger =
      TestDefaultBinaryMessengerBinding.instance.defaultBinaryMessenger;

  void failWith(String code) {
    messenger.setMockMethodCallHandler(channel, (call) async {
      throw PlatformException(code: code, message: 'token error');
    });
  }

  tearDown(() => messenger.setMockMethodCallHandler(channel, null));

  const cases = {
    'THESTAGE_TOKEN_MISSING': TokenErrorKind.missing,
    'THESTAGE_TOKEN_INVALID': TokenErrorKind.invalid,
    'THESTAGE_TOKEN_REVOKED': TokenErrorKind.revoked,
    'THESTAGE_TOKEN_UNVERIFIABLE': TokenErrorKind.unverifiable,
  };

  for (final entry in cases.entries) {
    test('initialize maps ${entry.key}', () async {
      failWith(entry.key);
      await expectLater(
        TheStageFlutterSDK.initialize(api_token: ''),
        throwsA(isA<TokenException>()
            .having((e) => e.kind, 'kind', entry.value)
            .having((e) => e.code, 'code', entry.key)),
      );
    });
  }

  test('start_model before initialize is a missing token', () async {
    failWith('THESTAGE_TOKEN_MISSING');
    await expectLater(
      TheStageFlutterSDK.start_model(
        model_name: 'tts',
        engines_path: 'TheStageAI/any',
      ),
      throwsA(isA<TokenException>()
          .having((e) => e.kind, 'kind', TokenErrorKind.missing)),
    );
  });

  test('a TokenException is still a PlatformException', () async {
    failWith('THESTAGE_TOKEN_INVALID');
    await expectLater(
      TheStageFlutterSDK.initialize(api_token: 'x'),
      throwsA(isA<PlatformException>()),
    );
  });
}
