import 'package:flutter/services.dart';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';

class GitHubCloneResult {
  final bool ok;
  final String path;
  final String message;

  const GitHubCloneResult({
    required this.ok,
    required this.path,
    required this.message,
  });

  factory GitHubCloneResult.fromMap(Map<Object?, Object?> map) =>
      GitHubCloneResult(
        ok: map['ok'] == true,
        path: '${map['path'] ?? ''}',
        message: '${map['message'] ?? ''}',
      );
}

class GitHubStatus {
  final String branch;
  final List<String> modified;
  final List<String> added;
  final List<String> removed;
  final List<String> untracked;
  final List<String> conflicting;

  const GitHubStatus({
    required this.branch,
    required this.modified,
    required this.added,
    required this.removed,
    required this.untracked,
    required this.conflicting,
  });

  factory GitHubStatus.fromMap(Map<Object?, Object?> map) => GitHubStatus(
        branch: '${map['branch'] ?? ''}',
        modified: _list(map['modified']),
        added: _list(map['added']),
        removed: _list(map['removed']),
        untracked: _list(map['untracked']),
        conflicting: _list(map['conflicting']),
      );

  static List<String> _list(Object? value) {
    if (value is! List) return const [];
    return value.whereType<String>().toList(growable: false);
  }
}

class GitHubRepositoryService {
  GitHubRepositoryService._();

  static final GitHubRepositoryService instance =
      GitHubRepositoryService._();
  static const MethodChannel _channel =
      MethodChannel('com.localmind.localmind/github');
  static const FlutterSecureStorage _secure =
      FlutterSecureStorage();
  static const _tokenKey = 'jarvis_github_pat';

  Future<void> saveToken(String token) async {
    final trimmed = token.trim();
    if (trimmed.isEmpty) {
      await _secure.delete(key: _tokenKey);
    } else {
      await _secure.write(key: _tokenKey, value: trimmed);
    }
  }

  Future<String> readToken() async =>
      await _secure.read(key: _tokenKey) ?? '';

  Future<GitHubCloneResult> clone(String repo, {String? token}) async {
    final selectedToken = token?.trim().isNotEmpty == true
        ? token!.trim()
        : await readToken();
    final value =
        await _channel.invokeMethod<Map<Object?, Object?>>(
      'clone',
      {
        'repo': repo,
        'token': selectedToken,
      },
    );
    if (value == null) {
      return const GitHubCloneResult(
        ok: false,
        path: '',
        message: 'تعذر الاتصال بخدمة GitHub.',
      );
    }
    return GitHubCloneResult.fromMap(value);
  }

  Future<List<String>> listRepositories() async {
    final value =
        await _channel.invokeMethod<List<Object?>>('listRepos');
    return value?.whereType<String>().toList(growable: false) ??
        const <String>[];
  }

  Future<List<String>> listFiles(String repo) async {
    final value = await _channel.invokeMethod<List<Object?>>(
      'listFiles',
      {'repo': repo},
    );
    return value?.whereType<String>().toList(growable: false) ??
        const <String>[];
  }

  Future<String> readFile(String repo, String path) async {
    final value = await _channel.invokeMethod<String>(
      'readFile',
      {'repo': repo, 'path': path},
    );
    return value ?? '';
  }

  Future<void> writeFile(String repo, String path, String content) =>
      _channel.invokeMethod<void>(
        'writeFile',
        {'repo': repo, 'path': path, 'content': content},
      );

  Future<bool> deleteFile(String repo, String path) async =>
      await _channel.invokeMethod<bool>(
        'deleteFile',
        {'repo': repo, 'path': path},
      ) ??
      false;

  Future<GitHubStatus> status(String repo) async {
    final value = await _channel.invokeMethod<Map<Object?, Object?>>(
      'status',
      {'repo': repo},
    );
    if (value == null) {
      return const GitHubStatus(
        branch: '',
        modified: [],
        added: [],
        removed: [],
        untracked: [],
        conflicting: [],
      );
    }
    return GitHubStatus.fromMap(value);
  }

  Future<bool> deleteRepository(String repo) async =>
      await _channel.invokeMethod<bool>(
        'deleteRepo',
        {'repo': repo},
      ) ??
      false;
}
