import 'package:flutter/material.dart';

import '../../data/services/jarvis_interface_service.dart';
import '../../data/services/jarvis_memory_service.dart';

class JarvisControlScreen extends StatefulWidget {
  const JarvisControlScreen({super.key});

  @override
  State<JarvisControlScreen> createState() => _JarvisControlScreenState();
}

class _JarvisControlScreenState extends State<JarvisControlScreen> {
  final _interface = JarvisInterfaceService.instance;
  final _memory = JarvisMemoryService.instance;
  JarvisInterfacePreferences _preferences =
      JarvisInterfacePreferences.defaults;
  List<JarvisMemoryEntry> _memories = const [];

  @override
  void initState() {
    super.initState();
    _load();
  }

  Future<void> _load() async {
    final preferences = await _interface.read();
    final memories = await _memory.read();
    if (!mounted) return;
    setState(() {
      _preferences = preferences;
      _memories = memories;
    });
  }

  Future<void> _clearMemory() async {
    final approved = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('مسح ذاكرة جارفس؟'),
        content: const Text(
          'سيحذف الدروس والأخطاء التي تعلمها جارفس سابقًا.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('إلغاء'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('مسح'),
          ),
        ],
      ),
    );
    if (approved != true) return;
    await _memory.clear();
    await _load();
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(
        title: const Text('مركز جارفس'),
      ),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          Text(
            'تطوّر واجهة Jarvis',
            style: theme.textTheme.titleLarge,
          ),
          const SizedBox(height: 10),
          Card(
            child: Padding(
              padding: const EdgeInsets.all(12),
              child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: [
                  const Text('لون الجارفس'),
                  const SizedBox(height: 8),
                  Wrap(
                    spacing: 8,
                    children: [
                      for (final accent in const ['blue', 'cyan', 'violet'])
                        ChoiceChip(
                          label: Text(accent),
                          selected: _preferences.accent == accent,
                          onSelected: (selected) async {
                            if (!selected) return;
                            await _interface.setAccent(accent);
                            await _load();
                          },
                        ),
                    ],
                  ),
                  const SizedBox(height: 12),
                  const Text('كثافة الواجهة'),
                  const SizedBox(height: 8),
                  SegmentedButton<String>(
                    segments: const [
                      ButtonSegment(
                        value: 'comfortable',
                        label: Text('مريحة'),
                      ),
                      ButtonSegment(
                        value: 'compact',
                        label: Text('مضغوطة'),
                      ),
                    ],
                    selected: {_preferences.density},
                    onSelectionChanged: (value) async {
                      await _interface.setDensity(value.first);
                      await _load();
                    },
                  ),
                  const Divider(height: 24),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('الصوت العربي'),
                    value: _preferences.arabicVoice,
                    onChanged: (value) async {
                      await _interface.setArabicVoice(value);
                      await _load();
                    },
                  ),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('إشعارات العمل في الخلفية'),
                    value: _preferences.notifications,
                    onChanged: (value) async {
                      await _interface.setNotifications(value);
                      await _load();
                    },
                  ),
                  SwitchListTile(
                    contentPadding: EdgeInsets.zero,
                    title: const Text('تعلم Jarvis من الأخطاء'),
                    subtitle: const Text(
                      'يحفظ درسًا محليًا ويطلب موافقتك قبل استخدامه مستقبلاً.',
                    ),
                    value: _preferences.learningEnabled,
                    onChanged: (value) async {
                      await _interface.setLearning(value);
                      await _load();
                    },
                  ),
                ],
              ),
            ),
          ),
          const SizedBox(height: 16),
          Row(
            children: [
              Text(
                'ذاكرة Jarvis',
                style: theme.textTheme.titleLarge,
              ),
              const Spacer(),
              TextButton(
                onPressed: _memories.isEmpty ? null : _clearMemory,
                child: const Text('مسح'),
              ),
            ],
          ),
          const SizedBox(height: 8),
          if (_memories.isEmpty)
            const Card(
              child: Padding(
                padding: EdgeInsets.all(16),
                child: Text(
                  'لا توجد ذكريات محفوظة بعد. ستتعلم Jarvis فقط بعد موافقتك.',
                ),
              ),
            )
          else
            for (final memory in _memories)
              Card(
                margin: const EdgeInsets.only(bottom: 8),
                child: ListTile(
                  leading: Icon(
                    memory.kind == 'error'
                        ? Icons.error_outline
                        : Icons.lightbulb_outline,
                  ),
                  title: Text(memory.text),
                  subtitle: Text(
                    '${memory.kind} • ${DateTime.fromMillisecondsSinceEpoch(memory.timestamp).toLocal()}',
                  ),
                ),
              ),
        ],
      ),
    );
  }
}
