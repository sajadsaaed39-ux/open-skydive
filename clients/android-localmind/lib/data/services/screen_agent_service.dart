import 'package:flutter/services.dart';

class ScreenAgentService {
  ScreenAgentService._();

  static final ScreenAgentService instance = ScreenAgentService._();
  static const MethodChannel _channel =
      MethodChannel('com.localmind.localmind/screen_agent');

  Future<bool> isEnabled() async {
    final value = await _channel.invokeMethod<bool>('isEnabled');
    return value ?? false;
  }

  Future<void> openSettings() => _channel.invokeMethod<void>('openSettings');

  Future<String> capture() async {
    final path = await _channel.invokeMethod<String>('capture');
    if (path == null || path.isEmpty) {
      throw StateError('The Android screen could not be captured.');
    }
    return path;
  }

  Future<bool> hasPasswordField() async =>
      await _channel.invokeMethod<bool>('hasPassword') ?? false;

  Future<bool> tap(double x, double y) async =>
      await _channel.invokeMethod<bool>('tap', {'x': x, 'y': y}) ?? false;

  Future<bool> swipe(
    double x1,
    double y1,
    double x2,
    double y2,
  ) async =>
      await _channel.invokeMethod<bool>('swipe', {
        'x1': x1,
        'y1': y1,
        'x2': x2,
        'y2': y2,
      }) ??
      false;

  Future<bool> back() async =>
      await _channel.invokeMethod<bool>('back') ?? false;

  Future<bool> home() async =>
      await _channel.invokeMethod<bool>('home') ?? false;

  Future<bool> typeText(String text) async =>
      await _channel.invokeMethod<bool>('type', {'text': text}) ?? false;
}
