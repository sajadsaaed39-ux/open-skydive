import 'dart:convert';

import 'package:shared_preferences/shared_preferences.dart';

class JarvisMemoryEntry {
  final String text;
  final String kind;
  final int timestamp;

  const JarvisMemoryEntry({
    required this.text,
    required this.kind,
    required this.timestamp,
  });

  Map<String, dynamic> toJson() => {
        'text': text,
        'kind': kind,
        'timestamp': timestamp,
      };

  factory JarvisMemoryEntry.fromJson(Map<String, dynamic> json) =>
      JarvisMemoryEntry(
        text: '${json['text'] ?? ''}',
        kind: '${json['kind'] ?? 'lesson'}',
        timestamp: (json['timestamp'] as num?)?.toInt() ??
            DateTime.now().millisecondsSinceEpoch,
      );
}

class JarvisMemoryService {
  JarvisMemoryService._();

  static final JarvisMemoryService instance = JarvisMemoryService._();
  static const _key = 'jarvis_learning_memory';
  static const _rulesKey = 'jarvis_personal_rules';

  Future<List<JarvisMemoryEntry>> read() async {
    final preferences = await SharedPreferences.getInstance();
    final raw = preferences.getString(_key);
    if (raw == null || raw.isEmpty) return const [];
    final decoded = jsonDecode(raw);
    if (decoded is! List) return const [];
    return decoded
        .whereType<Map>()
        .map(
          (item) => JarvisMemoryEntry.fromJson(
            item.map((key, value) => MapEntry('$key', value)),
          ),
        )
        .take(100)
        .toList(growable: false);
  }

  Future<void> remember(String text, {String kind = 'lesson'}) async {
    final trimmed = text.trim();
    if (trimmed.isEmpty) return;
    final entries = await read();
    entries.removeWhere(
      (entry) => entry.text.toLowerCode() == trimmed.toLowerCode(),
    );
    entries.insert(
      0,
      JarvisMemoryEntry(
        text: trimmed,
        kind: kind,
        timestamp: DateTime.now().millisecondsSinceEpoch,
      ),
    );
    await _write(entries.take(100).toList());
  }

  Future<void> clear() async {
    final preferences = await SharedPreferences.getInstance();
    await preferences.remove(_key);
  }

  Future<String> readContext() async {
    final entries = await read();
    if (entries.isEmpty) return '';
    return entries
        .take(12)
        .map((entry) => '- [${entry.kind}] ${entry.text}')
        .join('\n');
  }

  Future<String> personalRules() async {
    final preferences = await SharedPreferences.getInstance();
    return preferences.getString(_rulesKey)?.trim() ?? '';
  }

  Future<void> _write(List<JarvisMemoryEntry> entries) async {
    final preferences = await SharedPreferences.getInstance();
    await preferences.setString(
      _key,
      jsonEncode(entries.map((entry) => entry.toJson()).toList()),
    );
  }
}

extension on String {
  String toLowerCode() => toLowerCase();
}
