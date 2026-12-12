#!/usr/bin/env python3
"""Static source/resource/workflow checks. Does not run javac, Gradle or an APK."""
import argparse
import ast
import hashlib
from pathlib import Path
import re
import sys
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'app/src/main/java/com/iqonli/ezbpm'


def check(condition, message):
    if not condition:
        raise AssertionError(message)


def method(source, name):
    found = re.search(r'\b' + re.escape(name) + r'\([^;{}]*\)\s*\{', source)
    check(found is not None, 'Missing method: ' + name)
    start = found.end()
    depth = 1
    for i in range(start, len(source)):
        depth += (source[i] == '{') - (source[i] == '}')
        if depth == 0:
            return source[start:i]
    raise AssertionError('Unclosed method: ' + name)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument('--require-java-parser', action='store_true')
    args = parser.parse_args()
    java_files = sorted((ROOT / 'app/src').rglob('*.java'))
    try:
        from tree_sitter import Language, Parser
        import tree_sitter_java
    except ImportError:
        if args.require_java_parser:
            raise AssertionError('Install tools/check-requirements.txt before checking Java syntax')
        print('SKIP Java syntax parser (dependency not installed)')
    else:
        java_parser = Parser(Language(tree_sitter_java.language()))
        for path in java_files:
            tree = java_parser.parse(path.read_bytes())
            check(not tree.root_node.has_error, 'Java syntax error: ' + str(path.relative_to(ROOT)))
        print(f'PASS Java syntax: {len(java_files)} sources (no type checking or compilation)')

    xml_files = list((ROOT / 'app/src/main').rglob('*.xml'))
    for path in xml_files:
        ET.parse(path)
    check((ROOT / 'app/src/main/res/drawable/ic_deselect_all.xml').is_file(), 'Missing deselect icon')
    # Resolve locally defined resource references in Java; Android platform resources are excluded.
    for path in java_files:
        text = path.read_text()
        for kind, name in re.findall(r'(?<!android\.)(?<!\w)R\.(drawable|raw|xml)\.(\w+)', text):
            check(any((ROOT / 'app/src/main/res').glob(f'{kind}*/{name}.*')), f'Missing resource {kind}/{name} in {path.name}')
    print(f'PASS XML and resource references: {len(xml_files)} XML files')

    for path in (ROOT / 'tools').glob('*.py'):
        ast.parse(path.read_text(), filename=str(path))
    print('PASS Python script syntax')

    import yaml
    # BaseLoader keeps the GitHub Actions key "on" as a string, rather than YAML 1.1 boolean.
    for path in (ROOT / '.github/workflows').glob('*.yml'):
        workflow = yaml.load(path.read_text(), Loader=yaml.BaseLoader)
        check('on' in workflow and 'jobs' in workflow, f'Invalid workflow: {path.name}')
        for job in workflow['jobs'].values():
            for step in job.get('steps', []):
                if 'run' in step:
                    # bash -n parses commands only; it never executes them.
                    import subprocess
                    result = subprocess.run(['bash', '-n'], input=step['run'], text=True, capture_output=True)
                    check(result.returncode == 0, f'Shell syntax error in {path.name}: {result.stderr}')
    print('PASS workflow YAML and shell syntax')

    activity = (JAVA / 'MainActivity.java').read_text()
    blur = method(activity, 'watch')
    check('setOnFocusChangeListener' in blur and 'if (focused) return' in blur, 'Inputs must commit on blur')
    check('TextWatcher' not in blur and 'addTextChangedListener' not in blur, 'Numeric values must not apply during typing')
    batch = method(activity, 'showBatchReplace')
    check('exitMultiSelect()' not in batch and 'selectedCardIds.clear()' not in batch, 'Replacement clears selection')
    check('LoopProgram.validate(commandsFor(staged))' in batch, 'Replacement must validate atomically')
    check('onInterceptTouchEvent' in activity and 'return multiSelectMode ||' in activity, 'Card selection misses child controls')
    check('取消全选' in activity and 'if (!allSelected)' in method(activity, 'selectAllCards'), 'Select-all must toggle')
    check('Toast.LENGTH_LONG' not in activity, 'Error-length Toast remains in MainActivity')
    messages = (JAVA / 'AppMessages.java').read_text()
    check('show(activity, message)' in messages, 'Error title must be 错误')
    check('.setPositiveButton("确定", null)' in messages, 'Missing 确定 error button')
    snapshot = (JAVA / 'LoopSnapshot.java').read_text()
    check('item.set' in snapshot and 'item.name' in snapshot, 'SET missing from undo snapshots')
    check('b.putBoolean("set", set)' in activity and 'item.put("set", card.set)' in activity, 'SET persistence missing')
    print('PASS editing, selection, error-dialog and persistence source invariants')
    styles = ET.parse(ROOT / 'app/src/main/res/values/styles.xml').getroot()
    theme = next(x for x in styles.findall('style') if x.attrib['name']=='AppTheme')
    check(theme.attrib['parent']=='@android:style/Theme.Material.Light', 'Native ActionBar theme missing')
    check('onCreateOptionsMenu' in activity and 'LinearLayout bar = row()' not in activity, 'Native toolbar not installed')
    check('UiIcons.get(this,resource)' in activity and '.setImageResource(' not in activity, 'Icons must use system-first resolver')
    check('getIdentifier(system,"drawable","android")' in (JAVA / 'UiIcons.java').read_text(), 'System-first lookup missing')
    check('item.slide' in snapshot and 'item.min' in snapshot and 'item.step' in snapshot, 'SLIDE undo fields missing')
    check('b.putBoolean("slide", slide)' in activity and 'item.put("slide",card.slide)' in activity, 'SLIDE persistence missing')
    check('sliderEditingId>=0' in method(activity, 'commitHistory'), 'Slider drags must be one undo transaction')
    settings=(JAVA / 'SettingsActivity.java').read_text()
    check('by IQ Online Studio, github.com/iqonli/ezBPM. 本项目使用MIT许可证。' in settings, 'Settings intro missing')
    gradle=(ROOT / 'app/build.gradle').read_text()
    check('versionName "1.0.5"' in gradle and 'versionCode 6' in gradle, 'Version must advance to 1.0.5 (6)')
    release=(ROOT / '.github/workflows/build-apk.yml').read_text()
    check('ezBPM-1.0.5.apk' in release and "versionCode='6'" in release, 'Release workflow version mismatch')
    check('SHOW_AS_ACTION_IF_ROOM' not in method(activity, 'onCreateOptionsMenu'), 'All four toolbar actions must stay visible')
    check('item.setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)' in activity, 'Toolbar actions must be ALWAYS visible')
    check('intro.setTextColor' not in settings, 'Settings paragraph must use the existing gray label color')
    check(settings.count('new LinearLayout.LayoutParams(1,dp(16))')==2, 'Paragraph needs spacing before and after')
    check(not (ROOT / 'CHECK_RESULTS.md').exists() and not (ROOT / 'TERMUX.md').exists(), 'Do not generate removed documents')
    for name in ['UPDATE_NOTES.md','BACKEND_ACCEPTANCE.md','TESTING.md']:
        check((ROOT / 'docs' / name).is_file() and not (ROOT / name).exists(), 'Document must live in docs/: '+name)
    menu_state=method(activity,'updateMenuState')
    check('drawable.setTint(enabled ? BLUE : MUTED)' in menu_state and 'drawable.setAlpha(enabled ? 255 : 97)' in menu_state, 'Disabled action icons must turn gray')
    check('updateMenuState(undoMenu,' in activity and 'updateMenuState(redoMenu,' in activity and 'updateMenuState(editorMenu,' in activity, 'All three actions need disabled feedback')
    parameter=method(activity,'addSliderParameter')
    check('LinearLayout cell=row()' in parameter, 'MIN/MAX/STEP labels must be inline with inputs')
    check('content.setElevation(dp(2))' in activity and 'slider.setElevation(dp(2))' in activity, 'Slider must be above watermark')
    check('variable.name="var1"' in activity and 'play.vibration=true' in activity and 'wait.value = "var1"' in activity, 'First-run default loop mismatch')
    print('PASS native toolbar, icon fallback, SLIDE transactions/persistence and version alignment')

    archive = ROOT / 'app/src/main/samples.zip'
    check(archive.is_file(), 'Missing bundled Sample archive')
    # Frozen original archive: this change must not modify the Sample data.
    expected = (ROOT / 'tools/original-samples.sha256').read_text().split()[0]
    check(hashlib.sha256(archive.read_bytes()).hexdigest() == expected, 'Original Sample archive changed')
    with zipfile.ZipFile(archive) as z:
        check(z.testzip() is None, 'Corrupt Sample archive')
    print('PASS original Sample archive checksum and ZIP integrity')
    print('Static checks passed. Behavioral tests and compilation run in GitHub Actions.')


if __name__ == '__main__':
    try:
        main()
    except Exception as error:
        print('FAIL:', error, file=sys.stderr)
        sys.exit(1)
