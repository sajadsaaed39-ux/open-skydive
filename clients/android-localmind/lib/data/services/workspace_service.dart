import 'package:flutter/services.dart';

class WorkspaceService {
  WorkspaceService._();

  static final WorkspaceService instance = WorkspaceService._();
  static const MethodChannel _channel =
      MethodChannel('com.localmind.localmind/workspace');

  Future<String?> getWorkspace() =>
      _channel.invokeMethod<String>('getWorkspace');

  Future<String?> pickWorkspace() =>
      _channel.invokeMethod<String>('pickWorkspace');

  Future<void> clearWorkspace() =>
      _channel.invokeMethod<void>('clearWorkspace');

  Future<List<String>> listFiles() async {
    final result =
        await _channel.invokeMethod<List<Object?>>('listFiles');
    return result?.whereType<String>().toList(growable: false) ??
        const <String>[];
  }

  Future<String> readFile(String path) async {
    final value = await _channel.invokeMethod<String>(
      'readFile',
      {'path': path},
    );
    if (value == null) throw StateError('تعذر قراءة الملف.');
    return value;
  }

  Future<void> writeFile(String path, String content) =>
      _channel.invokeMethod<void>(
        'writeFile',
        {'path': path, 'content': content},
      );

  Future<bool> deleteFile(String path) async =>
      await _channel.invokeMethod<bool>(
        'deleteFile',
        {'path': path},
      ) ??
      false;
}
