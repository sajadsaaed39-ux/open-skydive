import 'package:flutter/material.dart';

import '../../data/services/terminal_service.dart';

class TerminalScreen extends StatefulWidget {
  const TerminalScreen({super.key});

  @override
  State<TerminalScreen> createState() => _TerminalScreenState();
}

class _TerminalScreenState extends State<TerminalScreen> {
  final TerminalService _terminal = TerminalService.instance;
  final TextEditingController _command = TextEditingController();
  final ScrollController _scroll = ScrollController();
  final List<String> _history = [];
  final List<String> _commands = [];
  bool _running = false;
  String _directory = '';

  @override
  void initState() {
    super.initState();
    _loadDirectory();
  }

  @override
  void dispose() {
    _command.dispose();
    _scroll.dispose();
    super.dispose();
  }

  Future<void> _loadDirectory() async {
    final directory = await _terminal.getDirectory();
    if (!mounted) return;
    setState(() {
      _directory = directory ?? '';
      _history
        ..clear()
        ..add('صندوق Jarvis جاهز.');
    });
  }

  Future<void> _run() async {
    final command = _command.text.trim();
    if (command.isEmpty || _running) return;
    setState(() {
      _running = true;
      _commands.insert(0, command);
      _history.add('\njarvis:\$ $command');
    });
    _command.clear();
    final result = await _terminal.execute(command);
    if (!mounted) return;
    setState(() {
      _running = false;
      if (result.output.isNotEmpty) _history.add(result.output);
      _history.add(
        result.ok
            ? '[نجح، خروج ${result.exitCode}]'
            : '[فشل، خروج ${result.exitCode}]',
      );
    });
    await Future<void>.delayed(const Duration(milliseconds: 30));
    if (_scroll.hasClients) {
      await _scroll.animateTo(
        _scroll.position.maxScrollExtent,
        duration: const Duration(milliseconds: 180),
        curve: Curves.easeOut,
      );
    }
  }

  Future<void> _reset() async {
    await _terminal.stop();
    await _terminal.reset();
    if (!mounted) return;
    setState(() {
      _history
        ..clear()
        ..add('تمت إعادة صندوق Jarvis.');
      _commands.clear();
    });
  }

  void _insertCommon(String command) {
    setState(() {
      _command.text = command;
      _command.selection =
          TextSelection.collapsed(offset: _command.text.length);
    });
  }

  @override
  Widget build(BuildContext context) {
    final theme = Theme.of(context);
    return Scaffold(
      appBar: AppBar(
        title: const Text('طرفية Jarvis'),
        actions: [
          IconButton(
            tooltip: 'إيقاف الأمر',
            onPressed: _running ? _terminal.stop : null,
            icon: const Icon(Icons.stop_circle_outlined),
          ),
          IconButton(
            tooltip: 'إعادة الصندوق',
            onPressed: _reset,
            icon: const Icon(Icons.cleaning_services_outlined),
          ),
        ],
      ),
      body: Column(
        children: [
          Container(
            width: double.infinity,
            color: theme.colorScheme.surfaceContainerHigh,
            padding: const EdgeInsets.symmetric(horizontal: 12, vertical: 8),
            child: Text(
              _directory.isEmpty ? 'جاريس Sandbox' : _directory,
              maxLines: 2,
              overflow: TextOverflow.ellipsis,
              style: theme.textTheme.labelMedium?.copyWith(
                fontFamily: 'monospace',
              ),
            ),
          ),
          SingleChildScrollView(
            scrollDirection: Axis.horizontal,
            padding: const EdgeInsets.symmetric(horizontal: 8, vertical: 6),
            child: Row(
              children: [
                _ChipButton('ls', () => _insertCommon('ls -la')),
                _ChipButton('pwd', () => _insertCommon('pwd')),
                _ChipButton('mkdir', () => _insertCommon('mkdir project')),
                _ChipButton('touch', () => _insertCommon('touch README.md')),
                _ChipButton('echo', () => _insertCommon('echo "Hello Jarvis"')),
                _ChipButton('cat', () => _insertCommon('cat README.md')),
                _ChipButton('grep', () => _insertCommon('grep -R "" .')),
              ],
            ),
          ),
          Expanded(
            child: Container(
              width: double.infinity,
              margin: const EdgeInsets.symmetric(horizontal: 8),
              padding: const EdgeInsets.all(12),
              decoration: BoxDecoration(
                color: const Color(0xFF090B10),
                borderRadius: BorderRadius.circular(12),
                border: Border.all(
                  color: theme.colorScheme.outlineVariant,
                ),
              ),
              child: ListView.builder(
                controller: _scroll,
                itemCount: _history.length,
                itemBuilder: (context, index) => Text(
                  _history[index],
                  style: const TextStyle(
                    color: Color(0xFFE6EDF3),
                    fontFamily: 'monospace',
                    fontSize: 13,
                    height: 1.45,
                  ),
                ),
              ),
            ),
          ),
          Padding(
            padding: const EdgeInsets.all(8),
            child: Row(
              children: [
                const Text('jarvis:\$ ',
                    style: TextStyle(fontFamily: 'monospace')),
                Expanded(
                  child: TextField(
                    controller: _command,
                    enabled: !_running,
                    autocorrect: false,
                    enableSuggestions: false,
                    onSubmitted: (_) => _run(),
                    decoration: const InputDecoration(
                      isDense: true,
                      hintText: 'اكتب أمرًا',
                    ),
                  ),
                ),
                IconButton(
                  onPressed: _running ? null : _run,
                  icon: const Icon(Icons.send),
                  tooltip: 'تنفيذ',
                ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _ChipButton extends StatelessWidget {
  const _ChipButton(this.label, this.onPressed);

  final String label;
  final VoidCallback onPressed;

  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsetsDirectional.only(end: 6),
        child: ActionChip(
          label: Text(label),
          onPressed: onPressed,
        ),
      );
}
