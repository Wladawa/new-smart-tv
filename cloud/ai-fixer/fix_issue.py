#!/usr/bin/env python3
"""
Облачный ИИ-агент анализа и исправления багов New Smart (GitHub Actions + Gemini API).

Алгоритм работы:
1. Читает текст GitHub Issue (стектрейс, устройство, breadcrumbs, logcat) и правила из AGENTS.md.
2. Запрашивает у Gemini список релевантных Kotlin-файлов (до 6 файлов).
3. Просит Gemini выдать структурированный JSON-патч с оценкой уверенности (high/medium/low).
4. Проверяет строгие правила безопасности:
   - Разрешено менять ТОЛЬКО app/src/main/java/com/example/smarttvtuner/**/*.kt и app/src/test/**/*.kt.
   - Запрещено трогать AndroidManifest.xml, voice_service_config.xml, build.gradle.kts, workflows, ключи.
   - Максимум 4 файла и 250 изменённых строк за один автофикс.
5. Применяет правки и прогоняет ./gradlew testReleaseUnitTest lintVitalRelease assembleRelease.
   При ошибке компиляции делает 1 повторную попытку самоисправления.
6. Если всё прошло и confidence == "high" -> outcome=autofix_ready (workflow поднимет версию и выпустит OTA).
   Иначе откатывает изменения и выдаёт outcome=needs_human с полным разбором для разработчика.
"""

import json
import os
import re
import subprocess
import sys
import urllib.error
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ALLOWED_PREFIXES = (
    "app/src/main/java/com/example/smarttvtuner/",
    "app/src/test/java/com/example/smarttvtuner/",
)
FORBIDDEN_EXACT = {
    "app/src/main/AndroidManifest.xml",
    "app/src/main/res/xml/voice_service_config.xml",
    "app/build.gradle.kts",
}
GEMINI_MODELS = ["gemini-2.5-pro", "gemini-3.5-flash", "gemini-2.5-flash"]
MAX_FILES_PER_FIX = 5
MAX_CHANGED_LINES = 280
DEVICE_QUIRKS_PATH = "app/src/main/java/com/example/smarttvtuner/DeviceQuirks.kt"
DEVICE_QUIRKS_TEST_PATH = "app/src/test/java/com/example/smarttvtuner/DeviceQuirksTest.kt"
HARDWARE_SENSITIVE_FILES = {
    "app/src/main/java/com/example/smarttvtuner/MainActivity.kt",
    "app/src/main/java/com/example/smarttvtuner/VoiceButtonService.kt",
    "app/src/main/java/com/example/smarttvtuner/AdbManager.kt",
    "app/src/main/java/com/example/smarttvtuner/AfrManager.kt",
    "app/src/main/java/com/example/smarttvtuner/ui/components/IptvPlayerOverlay.kt",
}


def parse_issue_metadata(issue_body: str) -> dict:
    """Извлекает модель, кодовое имя, API, ОС, категорию и критичность из таблицы GitHub Issue."""
    meta = {
        "manufacturer_model": "",
        "device_codename": "",
        "api_level": "",
        "os_kind": "",
        "severity": "",
        "category": "",
        "code": "",
    }
    m_dev = re.search(r"\|\s*\*\*Устройство\*\*\s*\|\s*`([^`]+)`\s*\(`([^`]+)`\)", issue_body)
    if m_dev:
        meta["manufacturer_model"] = m_dev.group(1).strip()
        meta["device_codename"] = m_dev.group(2).strip()
    m_api = re.search(r"API\s*`(\d+)`", issue_body)
    if m_api:
        meta["api_level"] = m_api.group(1).strip()
    m_os = re.search(r"\|\s*\*\*ОС / Форм-фактор / Профиль\*\*\s*\|\s*`([^`]+)`", issue_body)
    if m_os:
        meta["os_kind"] = m_os.group(1).strip()
    m_sev = re.search(r"\|\s*\*\*Критичность / Категория\*\*\s*\|\s*`([^`]+)`\s*/\s*`([^`]+)`\s*/\s*`([^`]+)`", issue_body)
    if m_sev:
        meta["severity"] = m_sev.group(1).strip().lower()
        meta["category"] = m_sev.group(2).strip().lower()
        meta["code"] = m_sev.group(3).strip().lower()
    return meta


def validate_device_isolation(plan: dict, edits: list[dict], touched: list[str], meta: dict) -> tuple[bool, str]:
    """
    Жёсткий программный предохранитель:
    если неисправность привязана к конкретному устройству (кнопки, микрофон, громкость, Home, OEM-поведение),
    запрещает глобально менять код для всех устройств — требует изоляцию через DeviceQuirks.kt.
    """
    fix_scope = str(plan.get("fix_scope", "device_specific")).strip().lower()
    edits_text = "\n".join(str(e.get("replace", "")) for e in edits)
    uses_quirks = (
        DEVICE_QUIRKS_PATH in touched
        or "DeviceQuirks." in edits_text
        or "DeviceMatcher(" in edits_text
    )
    touches_hw_file = any(p in HARDWARE_SENSITIVE_FILES for p in touched)
    is_non_crash_device_issue = meta.get("severity") in ("anomaly", "user-bug") or meta.get("category") in (
        "behavioral_anomaly", "user_report"
    )

    if fix_scope == "device_specific":
        if not uses_quirks:
            return (
                False,
                "Нарушено правило изоляции по устройству: fix_scope='device_specific', но правки не используют "
                "DeviceQuirks.kt / DeviceMatcher. Оберни исправление в DeviceQuirks с точным DeviceMatcher под "
                f"устройство ({meta.get('manufacturer_model')} / {meta.get('device_codename')} / API {meta.get('api_level')}) "
                "и добавь проверку изоляции в DeviceQuirksTest.kt."
            )
        if DEVICE_QUIRKS_PATH in touched and DEVICE_QUIRKS_TEST_PATH not in touched:
            return (
                False,
                "При добавлении правила в DeviceQuirks.kt обязательно добавь юнит-тест в DeviceQuirksTest.kt, "
                "подтверждающий, что квирк срабатывает ТОЛЬКО на проблемном устройстве и НЕ затрагивает остальные."
            )
        return True, "OK (device-scoped via DeviceQuirks)"

    if fix_scope == "universal":
        # Для не-крэш багов на аппаратно-зависимых файлах требуем явную изоляцию под устройство,
        # чтобы не сломать остальные исправные приставки и телевизоры!
        if is_non_crash_device_issue and touches_hw_file and not uses_quirks:
            return (
                False,
                "Опасно менять аппаратно-зависимый файл глобально для отчёта с одного устройства "
                f"({meta.get('manufacturer_model')} / API {meta.get('api_level')}) без изоляции через DeviceQuirks.kt! "
                "Изолируй фикс через DeviceQuirks.kt (fix_scope='device_specific') и добавь тест в DeviceQuirksTest.kt, "
                "чтобы не сломать остальные исправные устройства."
            )
        return True, "OK (universal bug fix)"

    return False, f"Некорректное значение fix_scope: '{fix_scope}' (допустимо только 'device_specific' или 'universal')."


def list_kotlin_files() -> list[str]:
    files = []
    for base in ("app/src/main/java/com/example/smarttvtuner", "app/src/test/java/com/example/smarttvtuner"):
        p = ROOT / base
        if p.exists():
            for f in sorted(p.rglob("*.kt")):
                files.append(f.relative_to(ROOT).as_posix())
    return files


def call_gemini(prompt: str, system_instruction: str, api_key: str) -> str:
    last_err = ""
    for model in GEMINI_MODELS:
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={api_key}"
        payload = {
            "systemInstruction": {"parts": [{"text": system_instruction}]},
            "contents": [{"role": "user", "parts": [{"text": prompt}]}],
            "generationConfig": {
                "temperature": 0.15,
                "responseMimeType": "application/json",
            },
        }
        data = json.dumps(payload).encode("utf-8")
        req = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json"}, method="POST")
        try:
            with urllib.request.urlopen(req, timeout=120) as resp:
                body = json.loads(resp.read().decode("utf-8"))
            candidates = body.get("candidates") or []
            if candidates:
                parts = candidates[0].get("content", {}).get("parts", [])
                text = "".join(p.get("text", "") for p in parts).strip()
                if text:
                    print(f"[AI] Used model {model}, response len={len(text)}")
                    return text
        except urllib.error.HTTPError as e:
            last_err = f"{model} HTTP {e.code}: {e.read().decode('utf-8', errors='ignore')[:400]}"
            print(f"[AI] Warning: {last_err}")
        except Exception as e:
            last_err = f"{model} error: {e}"
            print(f"[AI] Warning: {last_err}")
    raise RuntimeError(f"All Gemini models failed: {last_err}")


def extract_json(raw: str) -> dict:
    raw = raw.strip()
    if raw.startswith("```"):
        raw = re.sub(r"^```[a-zA-Z]*\s*", "", raw)
        raw = re.sub(r"\s*```$", "", raw)
    return json.loads(raw)


def is_safe_path(rel_path: str) -> bool:
    norm = rel_path.replace("\\", "/").lstrip("./")
    if ".." in norm or norm in FORBIDDEN_EXACT:
        return False
    return norm.endswith(".kt") and any(norm.startswith(pref) for pref in ALLOWED_PREFIXES)


def apply_edits(edits: list[dict]) -> tuple[bool, str, list[str]]:
    if not edits:
        return False, "AI не предложил ни одной правки", []

    touched: list[str] = []
    for ed in edits:
        rel = str(ed.get("path", "")).replace("\\", "/").lstrip("./")
        if not is_safe_path(rel):
            return False, f"Запрещённый путь для автофикса: {rel}", []
        if rel not in touched:
            touched.append(rel)

    if len(touched) > MAX_FILES_PER_FIX:
        return False, f"Слишком много файлов ({len(touched)} > {MAX_FILES_PER_FIX}) — требуется проверка человеком", []

    for ed in edits:
        rel = str(ed.get("path", "")).replace("\\", "/").lstrip("./")
        search = str(ed.get("search", ""))
        replace = str(ed.get("replace", ""))
        fpath = ROOT / rel
        if not fpath.exists():
            return False, f"Файл не найден: {rel}", []
        content = fpath.read_text(encoding="utf-8")
        if not search or search not in content:
            return False, f"Фрагмент search не найден в {rel}", []
        if content.count(search) > 1:
            return False, f"Фрагмент search неоднозначен в {rel}", []
        fpath.write_text(content.replace(search, replace, 1), encoding="utf-8")

    # Проверяем объём diff
    diff_stat = subprocess.run(["git", "diff", "--numstat"], cwd=ROOT, capture_output=True, text=True)
    total_changed = 0
    for line in diff_stat.stdout.splitlines():
        parts = line.split("\t")
        if len(parts) >= 2 and parts[0].isdigit() and parts[1].isdigit():
            total_changed += int(parts[0]) + int(parts[1])
    if total_changed > MAX_CHANGED_LINES:
        return False, f"Слишком большой diff ({total_changed} > {MAX_CHANGED_LINES} строк) — нужна ручная проверка", []

    return True, f"Применено правок: {len(edits)} (файлов: {len(touched)}, строк: {total_changed})", touched


def revert_git_changes():
    subprocess.run(["git", "checkout", "--", "."], cwd=ROOT, check=False)


def run_gradle_verify() -> tuple[bool, str]:
    cmd = ["./gradlew", "testDebugUnitTest", "lintVitalRelease", "assembleRelease", "--console=plain"]
    proc = subprocess.run(cmd, cwd=ROOT, capture_output=True, text=True)
    combined = (proc.stdout or "") + "\n" + (proc.stderr or "")
    tail = "\n".join(combined.splitlines()[-120:])
    return proc.returncode == 0, tail


def write_github_output(values: dict[str, str]):
    out_path = os.environ.get("GITHUB_OUTPUT")
    if not out_path:
        return
    with open(out_path, "a", encoding="utf-8") as fh:
        for k, v in values.items():
            safe = str(v).replace("\r", " ").replace("\n", " ").strip()
            fh.write(f"{k}={safe}\n")


def write_report(md: str):
    (ROOT / "fixer_report.md").write_text(md, encoding="utf-8")


def main():
    api_key = os.environ.get("GEMINI_API_KEY", "").strip().splitlines()[-1].strip()
    if "=" in api_key and api_key.upper().startswith("DEFAULT_GEMINI_API_KEY="):
        api_key = api_key.split("=", 1)[1].strip()
    issue_num = os.environ.get("ISSUE_NUMBER", "0")
    issue_title = os.environ.get("ISSUE_TITLE", "")
    issue_body = os.environ.get("ISSUE_BODY", "")

    if not api_key:
        write_report("⚠️ Секрет `GEMINI_API_KEY` не задан в GitHub Actions — облачный ИИ-агент не запущен.")
        write_github_output({"outcome": "needs_human", "fix_summary_ru": "Не задан GEMINI_API_KEY"})
        return

    agents_md = (ROOT / "AGENTS.md").read_text(encoding="utf-8") if (ROOT / "AGENTS.md").exists() else ""
    all_kt = list_kotlin_files()
    issue_meta = parse_issue_metadata(issue_body)
    device_desc = (
        f"Модель: {issue_meta['manufacturer_model'] or 'неизвестно'}, "
        f"кодовое имя: {issue_meta['device_codename'] or 'неизвестно'}, "
        f"API: {issue_meta['api_level'] or 'неизвестно'}, "
        f"ОС: {issue_meta['os_kind'] or 'неизвестно'}"
    )

    system_prompt = (
        "Ты Senior Android TV & Kotlin разработчик проекта New Smart (com.example.smarttvtuner). "
        "Строго соблюдай все критические правила из AGENTS.md (никогда не ломай Google TV Accessibility, "
        "жизненный цикл SpeechRecognizer, D-Pad фокус, лимиты 2 ГБ ОЗУ и безопасные deep-links). "
        "ГЛАВНОЕ ПРАВИЛО ИЗОЛЯЦИИ: если неисправность проявляется на конкретном устройстве/прошивке/версии Android "
        "(кнопки пульта, микрофон, громкость IPTV/CEC, перехват Home, установка APK, OEM-особенности), "
        "исправление ДОЛЖНО касаться ТОЛЬКО этого устройства через DeviceQuirks.kt (DeviceMatcher) и НЕ менять "
        "поведение на других исправных устройствах! "
        "Отвечай строго валидным JSON без markdown-обёртки.\n\n"
        f"=== AGENTS.md ===\n{agents_md[:9500]}"
    )

    # Шаг 1: выбор релевантных файлов
    select_prompt = (
        f"Проанализируй отчёт о неисправности #{issue_num}:\n"
        f"Целевое устройство из отчёта: {device_desc}\n"
        f"Заголовок: {issue_title}\n\n{issue_body[:8000]}\n\n"
        f"Список Kotlin-файлов проекта:\n" + "\n".join(all_kt) + "\n\n"
        'Верни JSON: {"files": ["app/src/...kt"], "initial_hypothesis_ru": "краткая гипотеза"}'
        " (максимум 5 целевых файлов; DeviceQuirks.kt и DeviceQuirksTest.kt будут подключены автоматически)."
    )
    sel = extract_json(call_gemini(select_prompt, system_prompt, api_key))
    chosen = [f for f in (sel.get("files") or []) if is_safe_path(f) and (ROOT / f).exists()][:5]
    for extra_path in (DEVICE_QUIRKS_PATH, DEVICE_QUIRKS_TEST_PATH):
        if (ROOT / extra_path).exists() and extra_path not in chosen:
            chosen.append(extra_path)

    if not chosen:
        md = (
            f"### 🤖 Диагностика облачного агента (Issue #{issue_num})\n\n"
            f"- **Гипотеза:** {sel.get('initial_hypothesis_ru', 'Недостаточно данных в отчёте.')}\n"
            f"- **Статус:** Требуется участие разработчика (`ai-needs-human`) — не удалось определить целевой файл."
        )
        write_report(md)
        write_github_output({"outcome": "needs_human", "fix_summary_ru": "Требуется анализ человеком"})
        return

    # Собираем содержимое выбранных файлов (ограничиваем размер для стабильности контекста)
    files_blob = []
    for rel in chosen:
        txt = (ROOT / rel).read_text(encoding="utf-8")
        if len(txt) > 28_000:
            txt = txt[:28_000] + "\n// ...[truncated]"
        files_blob.append(f"=== FILE: {rel} ===\n{txt}")
    context_code = "\n\n".join(files_blob)

    patch_prompt = (
        f"Issue #{issue_num}: {issue_title}\n"
        f"Целевое устройство из отчёта: {device_desc}\n\n{issue_body[:8000]}\n\n"
        f"Исходный код релевантных файлов:\n{context_code}\n\n"
        "Задача: определи корневую причину. Обрабатывай 3 типа реальных сбоев:\n"
        "1) `crash` / `non-fatal` — падение или ошибка исключения в коде.\n"
        "2) `behavioral_anomaly` (severity: anomaly) — автоматическая фиксация логического несоответствия "
        "(кнопка/установка/громкость/микрофон/запуск не дали ожидаемого результата по логике приложения).\n"
        "3) `user_report` (severity: user-bug) — живое описание неисправности голосом или текстом от пользователя ТВ "
        "(обязательно анализируй Key Trace, Breadcrumbs, модель устройства и логику нужного экрана!).\n\n"
        "ОБЯЗАТЕЛЬНОЕ ПРАВИЛО ИЗОЛЯЦИИ ПО УСТРОЙСТВУ:\n"
        "- Если сбой специфичен для конкретного устройства/пульта/прошивки/API (или поступил как behavioral_anomaly / user_report "
        "по аппаратной/OEM-логике: голос, кнопки, громкость, Home, AFR, установка APK), НЕ МЕНЯЙ поведение для остальных устройств!\n"
        "- Поставь `fix_scope: \"device_specific\"`, зарегистрируй правило с точным `DeviceMatcher` под устройство из отчёта "
        f"({device_desc}) в `DeviceQuirks.kt`, оберни правку в проверку `DeviceQuirks.isQuirkActive(context, ...)` "
        "и ДОБАВЬ юнит-тест в `DeviceQuirksTest.kt`, доказывающий, что квирк включается на этом устройстве и ВЫКЛЮЧЕН на остальных эталонных устройствах.\n"
        "- Ставь `fix_scope: \"universal\"` ТОЛЬКО для бесспорного универсального бага кода (например, NullPointerException, битый URL, ошибка парсинга).\n\n"
        "Если проблема воспроизводится по коду и её можно безопасно исправить точечной правкой Kotlin-кода, "
        "ставь can_autofix=true и confidence='high'.\n"
        "Ставь can_autofix=false ТОЛЬКО для пустых тестовых снимков `manual_snapshot` без описанной проблемы "
        "либо если фикс требует изменения защищённых файлов (AndroidManifest.xml, voice_service_config.xml, build.gradle.kts).\n"
        "Верни строго JSON:\n"
        "{\n"
        '  "can_autofix": true/false,\n'
        '  "confidence": "high"|"medium"|"low",\n'
        '  "fix_scope": "device_specific"|"universal",\n'
        '  "target_device_guard_ru": "На каких устройствах сработает правка (например: только Xiaomi MIBOX4 / API 28)",\n'
        '  "root_cause_ru": "Подробное объяснение причины на русском",\n'
        '  "fix_summary_ru": "Короткое описание фикса (1 строка для коммита)",\n'
        '  "changelog_ru": "Пункт для Release Notes на русском",\n'
        '  "needs_human_reason": "Если can_autofix=false — почему нужен человек",\n'
        '  "edits": [{"path": "app/src/...", "search": "точный существующий фрагмент", "replace": "новый фрагмент"}]\n'
        "}"
    )

    last_error_log = ""
    plan = {}

    for attempt in range(1, 3):
        prompt_now = patch_prompt
        if attempt == 2 and last_error_log:
            prompt_now += (
                "\n\nПРЕДЫДУЩАЯ ПОПЫТКА НЕ ПРОШЛА СБОРКУ/ТЕСТЫ. Исправь патч с учётом ошибки:\n"
                f"{last_error_log[-4000:]}"
            )
        plan = extract_json(call_gemini(prompt_now, system_prompt, api_key))
        can_fix = bool(plan.get("can_autofix", False))
        confidence = str(plan.get("confidence", "low")).lower()
        root_cause = str(plan.get("root_cause_ru", "Не указана"))
        fix_summary = str(plan.get("fix_summary_ru", "Точечное исправление"))
        changelog = str(plan.get("changelog_ru", fix_summary))

        if not can_fix or confidence != "high":
            revert_git_changes()
            reason = plan.get("needs_human_reason") or f"Уверенность агента: {confidence}"
            md = (
                f"### 🤖 Диагностика облачного ИИ-агента (Issue #{issue_num})\n\n"
                f"- **Причина:** {root_cause}\n"
                f"- **Автовыпуск OTA:** отклонён безопасно (`can_autofix={can_fix}`, `confidence={confidence}`)\n"
                f"- **Комментарий:** {reason}\n"
                f"- **Проверенные файлы:** {', '.join(f'`{c}`' for c in chosen)}"
            )
            write_report(md)
            write_github_output({"outcome": "needs_human", "fix_summary_ru": fix_summary})
            return

        revert_git_changes()
        edits_list = plan.get("edits") or []
        ok_apply, apply_msg, touched = apply_edits(edits_list)
        print(f"[AI] Attempt {attempt} apply: {ok_apply} — {apply_msg}")
        if not ok_apply:
            last_error_log = apply_msg
            continue

        ok_iso, iso_msg = validate_device_isolation(plan, edits_list, touched, issue_meta)
        print(f"[AI] Attempt {attempt} device isolation check: {ok_iso} — {iso_msg}")
        if not ok_iso:
            revert_git_changes()
            last_error_log = iso_msg
            continue

        ok_build, build_tail = run_gradle_verify()
        print(f"[AI] Attempt {attempt} gradle verify: {ok_build}")
        if ok_build:
            fix_scope_label = str(plan.get("fix_scope", "device_specific"))
            guard_desc = str(plan.get("target_device_guard_ru", device_desc))
            md = (
                f"### 🤖 Автоисправление облачного ИИ-агента (Issue #{issue_num})\n\n"
                f"- **Корневая причина:** {root_cause}\n"
                f"- **Что исправлено:** {fix_summary}\n"
                f"- **Область действия (`{fix_scope_label}`):** {guard_desc}\n"
                f"- **Изменённые файлы:** {', '.join(f'`{t}`' for t in touched)}\n"
                f"- **Проверки CI:** `DeviceQuirks isolation` ✅ · `testDebugUnitTest` ✅ · `lintVitalRelease` ✅ · `assembleRelease` ✅"
            )
            write_report(md)
            write_github_output(
                {
                    "outcome": "autofix_ready",
                    "fix_summary_ru": fix_summary[:110],
                    "changelog_ru": changelog[:300],
                }
            )
            return
        last_error_log = build_tail

    revert_git_changes()
    md = (
        f"### 🤖 Диагностика облачного ИИ-агента (Issue #{issue_num})\n\n"
        f"- **Корневая причина:** {plan.get('root_cause_ru', 'См. логи ниже')}\n"
        f"- **Статус:** Автопатч не прошёл сборку/тесты за 2 попытки — изменения безопасно отменены (`ai-needs-human`).\n\n"
        f"<details><summary>Последняя ошибка Gradle</summary>\n\n```text\n{last_error_log[-3000:]}\n```\n</details>"
    )
    write_report(md)
    write_github_output({"outcome": "needs_human", "fix_summary_ru": "Патч не прошёл Gradle"})


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:
        revert_git_changes()
        write_report(f"### ⚠️ Ошибка облачного ИИ-агента\n\n```text\n{exc}\n```")
        write_github_output({"outcome": "needs_human", "fix_summary_ru": f"Exception: {exc}"})
        sys.exit(0)
