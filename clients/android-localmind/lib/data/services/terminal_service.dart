import 'package:flutter/services.dart';

class TerminalResult {
  final bool ok;
  final int exitCode;
  final String output;

  const TerminalResult({
    required this.ok,
    required this.exitCode,
    required this.output,
  });

  factory TerminalResult.fromMap(Map<Object?, Object?> map) => TerminalResult(
        ok: map['ok'] == true,
        exitCode: (map['exitCode'] as num?)?.toInt() ?? -1,
        output: '${map['output'] ?? ''}',
      );
}

class TerminalService {
  TerminalService._();

  static final TerminalService instance = TerminalService._();
  static const MethodChannel _channel =
      MethodChannel('com.localmind.localmind/terminal');

  Future<TerminalResult> execute(String command) async {
    final value = await _channel.invokeMethod<Map<Object?, Object?>>(
      'execute',
      {'command': command},
    );
    if (value == null) {
      return const TerminalResult(
        ok: false,
        exitCode: -1,
        output: 'تعذر تشغيل الطرفية.',
      );
    }
    return TerminalResult.fromMap(value);
  }

  Future<void> stop() => _channel.invokeMethod<void>('stop');

  Future<void> reset() => _channel.invokeMethod<void>('reset');

  Future<String?> getDirectory() =>
      _channel.invokeMethod<String>('getDirectory');
}
