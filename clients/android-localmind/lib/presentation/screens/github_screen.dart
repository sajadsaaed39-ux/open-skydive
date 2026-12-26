import 'package:flutter/material.dart';

import '../../data/services/github_repository_service.dart';

class GitHubScreen extends StatefulWidget {
  const GitHubScreen({super.key});

  @override
  State<GitHubScreen> createState() => _GitHubScreenState();
}

class _GitHubScreenState extends State<GitHubScreen> {
  final GitHubRepositoryService _github =
      GitHubRepositoryService.instance;
  final TextEditingController _repo = TextEditingController();
  final TextEditingController _token = TextEditingController();
  final List<String> _repositories = [];
  final List<String> _files = [];
  String _status = 'ادخل مستودع GitHub للمراجعة والاستنساخ.';
  bool _working = false;
  String? _selectedRepo;

  @override
  void initState() {
    super.initState();
    _load();
  }

  @override
  void dispose() {
    _repo.dispose();
    _token.dispose();
    super.dispose();
  }

  Future<void> _load() async {
    final repos = await _github.listRepositories();
    final savedToken = await _github.readToken();
    if (!mounted) return;
    setState(() {
      _repositories
        ..clear()
        ..addAll(repos);
      _token.text = savedToken;
    });
  }

  Future<void> _saveToken() async {
    await _github.saveToken(_token.text);
    if (!mounted) return;
    setState(() => _status = 'تم حفظ رمز GitHub بأمان في مخزن Android المشفر.');
  }

  Future<void> _clone() async {
    final repo = _repo.text.trim();
    if (repo.isEmpty) {
      setState(() => _status = 'أدخل owner/repo أو رابط GitHub.');
      return;
    }
    setState(() {
      _working = true;
      _status = 'جارٍ استنساخ المستودع...';
    });
    await _github.saveToken(_token.text);
    final result = await _github.clone(repo);
    if (!mounted) return;
    setState(() {
      _working = false;
      _status = result.message;
    });
    await _load();
  }

  Future<void> _openRepository(String repo) async {
    setState(() {
      _selectedRepo = repo;
      _working = true;
      _status = 'تُقرأ ملفات المستودع...';
    });
    final files = await _github.listFiles(repo);
    final gitStatus = await _github.status(repo);
    if (!mounted) return;
    setState(() {
      _working = false;
      _files
        ..clear()
        ..addAll(files);
      _status =
          'الفرع ${gitStatus.branch} • ${gitStatus.modified.length} معدل • ${gitStatus.untracked.length} غير متتبع';
    });
  }

  Future<void> _editFile(String path) async {
    final repo = _selectedRepo;
    if (repo == null) return;
    final original = await _github.readFile(repo, path);
    if (!mounted) return;
    final controller = TextEditingController(text: original);
    final approved = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: Text(path),
        content: SizedBox(
          width: double.maxFinite,
          child: TextField(
            controller: controller,
            maxLines: 18,
            minLines: 8,
            decoration: const InputDecoration(
              border: OutlineInputBorder(),
            ),
          ),
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('إلغاء'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('تعديل الملف'),
          ),
        ],
      ),
    );
    if (approved != true) return;
    await _github.writeFile(repo, path, controller.text);
    if (!mounted) return;
    setState(() => _status = 'تم تعديل $path حسب موافقتك.');
  }

  Future<void> _deleteRepository(String repo) async {
    final approved = await showDialog<bool>(
      context: context,
      builder: (dialogContext) => AlertDialog(
        title: const Text('حذف نسخة المستودع؟'),
        content: Text(
          'سيحذف النسخة المحلية $repo من الهاتف، وليس المستودع على GitHub.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(dialogContext, false),
            child: const Text('إلغاء'),
          ),
          FilledButton(
            onPressed: () => Navigator.pop(dialogContext, true),
            child: const Text('حذف النسخة'),
          ),
        ],
      ),
    );
    if (approved != true) return;
    await _github.deleteRepository(repo);
    if (_selectedRepo == repo) {
      _selectedRepo = null;
      _files.clear();
    }
    await _load();
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      appBar: AppBar(
        title: const Text('مستودعات GitHub'),
      ),
      body: ListView(
        padding: const EdgeInsets.all(16),
        children: [
          const Text(
            'استنسخ مستودعًا مفتوحًا أو خاصًا واعرض ملفاته وعدّلها عبر وافقة كل تعديل.',
          ),
          const SizedBox(height: 12),
          TextField(
            controller: _repo,
            enabled: !_working,
            decoration: const InputDecoration(
              labelText: 'owner/repo أو رابط GitHub',
              border: OutlineInputBorder(),
            ),
          ),
          const SizedBox(height: 8),
          TextField(
            controller: _token,
            enabled: !_working,
            obscureText: true,
            decoration: const InputDecoration(
              labelText: 'PAT اختياري للمستودعات الخاصة',
              border: OutlineInputBorder(),
            ),
          ),
          const SizedBox(height: 8),
          Wrap(
            spacing: 8,
            children: [
              FilledButton.icon(
                onPressed: _working ? null : _clone,
                icon: const Icon(Icons.download_outlined),
                label: const Text('استنساخ'),
              ),
              OutlinedButton(
                onPressed: _working ? null : _saveToken,
                child: const Text('حفظ الرمز'),
              ),
              OutlinedButton(
                onPressed: _working ? null : _load,
                child: const Text('تحديث'),
              ),
            ],
          ),
          const SizedBox(height: 12),
          Text(_status),
          const SizedBox(height: 12),
          if (_repositories.isEmpty)
            const Card(
              child: Padding(
                padding: EdgeInsets.all(16),
                child: Text('لا توجد نسخ مستودعات على الهاتف بعد.'),
              ),
            )
          else
            for (final repo in _repositories)
              Card(
                child: ListTile(
                  leading: const Icon(Icons.folder_open_outlined),
                  title: Text(repo),
                  selected: _selectedRepo == repo,
                  onTap: () => _openRepository(repo),
                  trailing: IconButton(
                    tooltip: 'حذف النسخة المحلية',
                    onPressed: () => _deleteRepository(repo),
                    icon: const Icon(Icons.delete_outline),
                  ),
                ),
              ),
          if (_selectedRepo != null && _files.isNotEmpty) ...[
            const SizedBox(height: 12),
            Text(
              'ملفات $_selectedRepo',
              style: Theme.of(context).textTheme.titleMedium,
            ),
            const SizedBox(height: 8),
            for (final file in _files.take(300))
              Card(
                child: ListTile(
                  dense: true,
                  leading: const Icon(Icons.description_outlined),
                  title: Text(file),
                  onTap: () => _editFile(file),
                ),
              ),
          ],
        ],
      ),
    );
  }
}
