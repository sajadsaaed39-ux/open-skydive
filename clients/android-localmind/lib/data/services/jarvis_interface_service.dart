import 'package:shared_preferences/shared_preferences.dart';
import 'package:flutter/foundation.dart';

class JarvisInterfacePreferences {
  final String accent;
  final String density;
  final bool arabicVoice;
  final bool notifications;
  final bool learningEnabled;

  const JarvisInterfacePreferences({
    required this.accent,
    required this.density,
    required this.arabicVoice,
    required this.notifications,
    required this.learningEnabled,
  });

  static const defaults = JarvisInterfacePreferences(
    accent: 'blue',
    density: 'comfortable',
    arabicVoice: true,
    notifications: true,
    learningEnabled: true,
  );
}

class JarvisInterfaceService {
  JarvisInterfaceService._();

  static final JarvisInterfaceService instance = JarvisInterfaceService._();
  final ValueNotifier<JarvisInterfacePreferences> preferences =
      ValueNotifier(JarvisInterfacePreferences.defaults);

  static const _accent = 'jarvis_interface_accent';
  static const _density = 'jarvis_interface_density';
  static const _voice = 'jarvis_interface_arabic_voice';
  static const _notifications = 'jarvis_interface_notifications';
  static const _learning = 'jarvis_interface_learning';

  Future<JarvisInterfacePreferences> read() async {
    final preferences = await SharedPreferences.getInstance();
    final result = JarvisInterfacePreferences(
      accent: preferences.getString(_accent) ?? 'blue',
      density: preferences.getString(_density) ?? 'comfortable',
      arabicVoice: preferences.getBool(_voice) ?? true,
      notifications: preferences.getBool(_notifications) ?? true,
      learningEnabled: preferences.getBool(_learning) ?? true,
    );
    this.preferences.value = result;
    return result;
  }

  Future<void> setAccent(String accent) async {
    final preferences = await SharedPreferences.getInstance();
    await preferences.setString(_accent, accent);
    await _refresh();
  }

  Future<void> setDensity(String density) async {
    final preferences = await SharedPreferences.getInstance();
    await preferences.setString(_density, density);
    await _refresh();
  }

  Future<void> setArabicVoice(bool value) async {
    final preferences = await SharedPreferences.getInstance();
    await preferences.setBool(_voice, value);
    await _refresh();
  }

  Future<void> setNotifications(bool value) async {
    final preferences = await SharedPreferences.getInstance();
    await preferences.setBool(_notifications, value);
    await _refresh();
  }

  Future<void> setLearning(bool value) async {
    final preferences = await SharedPreferences.getInstance();
    await preferences.setBool(_learning, value);
    await _refresh();
  }

  Future<void> _refresh() async {
    final result = await read();
    preferences.value = result;
  }
}
