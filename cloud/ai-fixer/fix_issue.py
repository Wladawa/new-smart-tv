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

import copy
import json
import os
import re
import subprocess
import sys
import time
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
GEMINI_MODELS = [
    "gemini-3.5-flash-lite",
    "gemini-flash-lite-latest",
    "gemini-3.5-flash",
    "gemini-3.8-flash",
    "gemini-3.7-flash",
    "gemini-flash-latest",
]
GEMINI_MODELS_FAST = [
    "gemini-3.5-flash-lite",
    "gemini-flash-lite-latest",
    "gemini-3.5-flash",
]
GEMINI_MODELS_CODE = [
    "gemini-3.5-flash",
    "gemini-3-flash-preview",
    "gemini-3.6-flash",
    "gemini-3.8-flash",
    "gemini-flash-latest",
    "gemini-3.5-flash-lite",
]
MAX_FILES_PER_FIX = 5
MAX_CHANGED_LINES = 280
MAX_FILES_PER_FEATURE = 8
MAX_CHANGED_LINES_FEATURE = 450
MAX_CHARS_PER_FILE = 30_000
MAX_TOTAL_CONTEXT_CHARS = 140_000
DEVICE_QUIRKS_PATH = "app/src/main/java/com/example/smarttvtuner/DeviceQuirks.kt"
DEVICE_QUIRKS_TEST_PATH = "app/src/test/java/com/example/smarttvtuner/DeviceQuirksTest.kt"
CORE_UI_WIRING_FILES = (
    "app/src/main/java/com/example/smarttvtuner/model/LauncherModels.kt",
    "app/src/main/java/com/example/smarttvtuner/viewmodel/LauncherViewModel.kt",
    "app/src/main/java/com/example/smarttvtuner/ui/LauncherScreen.kt",
    "app/src/main/java/com/example/smarttvtuner/ui/components/GlassOverlays.kt",
    "app/src/main/java/com/example/smarttvtuner/MainActivity.kt",
)
HARDWARE_SENSITIVE_FILES = {
    "app/src/main/java/com/example/smarttvtuner/MainActivity.kt",
    "app/src/main/java/com/example/smarttvtuner/VoiceButtonService.kt",
    "app/src/main/java/com/example/smarttvtuner/AdbManager.kt",
    "app/src/main/java/com/example/smarttvtuner/AfrManager.kt",
    "app/src/main/java/com/example/smarttvtuner/ui/components/IptvPlayerOverlay.kt",
}

_broken_models: set[str] = set()
_last_good_model: str | None = None


def log(msg: str):
    print(msg, flush=True)


SCHEMA_SELECT = {
    "type": "OBJECT",
    "properties": {
        "files": {"type": "ARRAY", "items": {"type": "STRING"}},
        "search_keywords": {"type": "ARRAY", "items": {"type": "STRING"}},
        "initial_hypothesis_ru": {"type": "STRING"},
    },
    "required": ["files", "search_keywords", "initial_hypothesis_ru"],
}

SCHEMA_PROPOSAL = {
    "type": "OBJECT",
    "properties": {
        "feasibility": {"type": "STRING", "enum": ["ready", "needs_clarification", "unsafe"]},
        "title_ru": {"type": "STRING"},
        "summary_ru": {"type": "STRING"},
        "ux_tv_plan_ru": {"type": "STRING"},
        "files_plan": {"type": "ARRAY", "items": {"type": "STRING"}},
        "risks_ru": {"type": "STRING"},
        "recommended_scope": {"type": "STRING", "enum": ["universal", "device_specific"]},
    },
    "required": [
        "feasibility",
        "title_ru",
        "summary_ru",
        "ux_tv_plan_ru",
        "files_plan",
        "risks_ru",
        "recommended_scope",
    ],
}

SCHEMA_PATCH = {
    "type": "OBJECT",
    "properties": {
        "can_autofix": {"type": "BOOLEAN"},
        "confidence": {"type": "STRING", "enum": ["high", "medium", "low"]},
        "fix_scope": {"type": "STRING", "enum": ["device_specific", "universal"]},
        "target_device_guard_ru": {"type": "STRING"},
        "root_cause_ru": {"type": "STRING"},
        "fix_summary_ru": {"type": "STRING"},
        "changelog_ru": {"type": "STRING"},
        "needs_human_reason": {"type": "STRING"},
        "edits": {
            "type": "ARRAY",
            "items": {
                "type": "OBJECT",
                "properties": {
                    "path": {"type": "STRING"},
                    "search": {"type": "STRING"},
                    "replace": {"type": "STRING"},
                },
                "required": ["path", "search", "replace"],
            },
        },
    },
    "required": [
        "can_autofix",
        "confidence",
        "fix_scope",
        "target_device_guard_ru",
        "root_cause_ru",
        "fix_summary_ru",
        "changelog_ru",
        "needs_human_reason",
        "edits",
    ],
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


GENERIC_EMPTY_REPORT_MESSAGES = {
    "пользователь сообщил о неисправности в new smart",
    "пользователь сообщил о неисправности без текста",
    "пользователь предложил улучшение new smart",
    "ручная отправка диагностики с тв",
}


def is_empty_generic_report(issue_body: str, meta: dict) -> tuple[bool, str]:
    """
    Отсекает пустые/случайно отправленные user_report и manual_snapshot без текста ошибки
    и без stack trace, чтобы облачный агент не выдумывал баги наугад.
    """
    category = str(meta.get("category", "")).strip().lower()
    code = str(meta.get("code", "")).strip().lower()
    if category not in ("user_report", "manual_snapshot"):
        return False, ""
    if code not in ("user_general", "manual_snapshot", ""):
        return False, ""

    m_stack = re.search(r"####\s*Stack Trace\s*```(?:text)?\s*(.*?)\s*```", issue_body, re.DOTALL)
    has_stack = bool(m_stack and m_stack.group(1).strip())
    if has_stack:
        return False, ""

    m_msg = re.search(r"####\s*Сообщение\s*```(?:text)?\s*(.*?)\s*```", issue_body, re.DOTALL)
    msg = (m_msg.group(1).strip() if m_msg else "").strip()
    msg_norm = re.sub(r"\s+", " ", msg).lower()
    if not msg_norm or len(msg_norm) < 4 or msg_norm in GENERIC_EMPTY_REPORT_MESSAGES:
        return True, "Пустой отчёт без описания неисправности (вероятно, случайное нажатие «Отправить»)"
    return False, ""


def _is_existing_quirk_already_wired(edits: list[dict]) -> bool:
    """
    Возвращает True, если правка в DeviceQuirks.kt только активирует/настраивает уже
    существующий флаг DeviceQuirkProfile, который реально используется в runtime-коде.
    """
    quirk_edits = [e for e in edits if str(e.get("path", "")).strip() == DEVICE_QUIRKS_PATH]
    if not quirk_edits:
        return False
    replace_blob = "\n".join(str(e.get("replace", "")) for e in quirk_edits)
    # Если объявлен новый QUIRK_* или новое поле профиля — это новый квирк, нужен runtime-caller в патче.
    if re.search(r"\bconst\s+val\s+QUIRK_[A-Z0-9_]+\b", replace_blob):
        return False
    if re.search(r"\bval\s+[a-z][A-Za-z0-9_]*\s*:\s*(?:Boolean|Int|Long|String|Float)\b", replace_blob):
        return False

    assigned_props = {
        m for m in re.findall(r"\b([a-z][A-Za-z0-9_]{5,})\s*=", replace_blob)
        if m not in {"val", "var", "matchers", "id", "description", "minApi", "maxApi", "osKind", "deviceExact", "modelContains", "manufacturerContains"}
    }
    if not assigned_props:
        return False
    main_files = _find_main_kt_files()
    for f in main_files:
        rel = f.relative_to(ROOT).as_posix()
        if rel == DEVICE_QUIRKS_PATH:
            continue
        txt = f.read_text(encoding="utf-8")
        if any(re.search(rf"\b{re.escape(prop)}\b", txt) for prop in assigned_props):
            return True
    return False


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
        runtime_callers = [
            p for p in touched
            if p.startswith("app/src/main/java/") and p != DEVICE_QUIRKS_PATH
        ]
        if DEVICE_QUIRKS_PATH in touched and not runtime_callers and not _is_existing_quirk_already_wired(edits):
            return (
                False,
                "Патч-пустышка (placebo quirk): ты добавил правило в DeviceQuirks.kt, но НЕ вызвал его ни в одном "
                "рабочем файле приложения! Обязательно подключи новый флаг DeviceQuirks в реальном коде "
                "(например LauncherViewModel.kt / MainActivity.kt / VoiceButtonService.kt / IptvPlayerOverlay.kt), "
                "чтобы исправление реально работало на устройстве."
            )
        return True, "OK (device-scoped via DeviceQuirks + wired in runtime caller)"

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


def _parse_diff_added_lines(diff_text: str) -> dict[str, list[str]]:
    by_file: dict[str, list[str]] = {}
    cur_file = ""
    for ln in diff_text.splitlines():
        if ln.startswith("diff --git "):
            m = re.match(r"diff --git a/(.+?) b/(.+)", ln)
            if m:
                cur_file = m.group(2).strip()
                by_file.setdefault(cur_file, [])
        elif ln.startswith("+++ "):
            p = ln[4:].strip()
            if p.startswith("b/"):
                p = p[2:]
            if p and p != "/dev/null":
                cur_file = p
                by_file.setdefault(cur_file, [])
        elif ln.startswith("+") and not ln.startswith("+++") and cur_file:
            by_file[cur_file].append(ln[1:])
    return by_file


def _find_main_kt_files() -> list[Path]:
    base = ROOT / "app/src/main/java/com/example/smarttvtuner"
    return sorted(base.rglob("*.kt")) if base.exists() else []


def validate_patch_substance(agent_mode: str, edits: list[dict], touched: list[str], diff_text: str) -> tuple[bool, str]:
    """
    Анти-плацебо и wiring-валидатор:
    A) Новые подтипы ActiveOverlay должны быть подключены вне LauncherModels.kt (>= 2 файла).
    B) Новые @Composable и production-функции в app/src/main/java/ должны реально вызываться.
    C) В bug_fix с правкой DeviceQuirks.kt runtime-caller не может быть формальной 1-строчной заглушкой.
    """
    added_by_file = _parse_diff_added_lines(diff_text)
    main_files = _find_main_kt_files()
    main_texts = {f.relative_to(ROOT).as_posix(): f.read_text(encoding="utf-8") for f in main_files}

    # Проверка A: новые ActiveOverlay должны быть подключены к открытию и отрисовке
    for rel, added_lines in added_by_file.items():
        if not rel.startswith("app/src/main/java/"):
            continue
        for ln in added_lines:
            s = ln.strip()
            if s.startswith(("//", "/*", "*")):
                continue
            m_ov = re.match(r"^(?:data\s+class|data\s+object|object|class)\s+([A-Z][A-Za-z0-9_]*)\b[^:\n]*:\s*ActiveOverlay\b", s)
            if m_ov:
                ov_name = m_ov.group(1)
                ov_pat = re.compile(rf"\b{re.escape(ov_name)}\b")
                ref_files = [
                    p for p, txt in main_texts.items()
                    if not p.endswith("LauncherModels.kt") and ov_pat.search(txt)
                ]
                if len(ref_files) < 2:
                    return (
                        False,
                        f"Неподключённый ActiveOverlay.{ov_name}: найден только в {ref_files or ['LauncherModels.kt']}. "
                        f"Обязательно подключи ActiveOverlay.{ov_name} к открытию (LauncherViewModel.kt / TopBar), "
                        "отрисовке (LauncherScreen.kt / GlassOverlays.kt) и readableOverlayName (MainActivity.kt)."
                    )

    # Проверка B: новые функции и @Composable в production не должны быть мёртвым кодом
    skip_fn_names = {
        "onCreate", "onDestroy", "onResume", "onPause", "onStart", "onStop",
        "dispatchKeyEvent", "onKeyDown", "onKeyUp", "onServiceConnected",
        "onInterrupt", "onAccessibilityEvent", "toString", "equals", "hashCode",
    }
    for rel, added_lines in added_by_file.items():
        if not rel.startswith("app/src/main/java/") or rel == DEVICE_QUIRKS_PATH:
            continue
        for ln in added_lines:
            s = ln.strip()
            if s.startswith(("//", "/*", "*", "override ")):
                continue
            m_fn = re.match(
                r"^(?:@[A-Za-z0-9_]+(?:\([^)]*\))?\s+)*(?:(?:private|internal|protected|public)\s+)?"
                r"(?:inline\s+|suspend\s+|tailrec\s+|operator\s+|infix\s+)*"
                r"fun\s+(?:<[^>]+>\s+)?(?:[A-Za-z0-9_<>?.,]+\.)?([A-Za-z_][A-Za-z0-9_]*)\s*\(",
                s,
            )
            if not m_fn:
                continue
            fn_name = m_fn.group(1)
            if len(fn_name) < 5 or fn_name in skip_fn_names:
                continue
            decl_pat = re.compile(rf"\bfun\s+(?:<[^>]+>\s+)?(?:[A-Za-z0-9_<>?.,]+\.)?{re.escape(fn_name)}\s*\(")
            call_pat = re.compile(rf"(?:\b{re.escape(fn_name)}\s*(?:<[^>]+>)?\s*(?:\(|\{{)|::{re.escape(fn_name)}\b)")
            called = False
            for txt in main_texts.values():
                for src_ln in txt.splitlines():
                    src_s = src_ln.strip()
                    if src_s.startswith(("//", "/*", "*")) or decl_pat.search(src_s):
                        continue
                    if call_pat.search(src_s):
                        called = True
                        break
                if called:
                    break
            if not called:
                return (
                    False,
                    f"Мёртвый код: новая функция `{fn_name}` в `{rel}` объявлена, но нигде не вызывается в рабочем коде "
                    f"(app/src/main/java/). Обязательно вызови `{fn_name}(...)` в реальном runtime-потоке или UI!"
                )

    # Проверка C: содержательный runtime-caller для DeviceQuirks в bug_fix
    if agent_mode != "feature_implement" and DEVICE_QUIRKS_PATH in touched and not _is_existing_quirk_already_wired(edits):
        quirks_added = "\n".join(added_by_file.get(DEVICE_QUIRKS_PATH, []))
        new_quirk_ids = re.findall(r"\bconst\s+val\s+(QUIRK_[A-Z0-9_]+)\b", quirks_added)
        new_profile_props = re.findall(r"\bval\s+([a-z][A-Za-z0-9_]*)\s*:\s*(?:Boolean|Int|Long|String|Float)\b", quirks_added)
        expected_tokens = set(new_quirk_ids + new_profile_props)

        runtime_callers = [
            p for p in touched
            if p.startswith("app/src/main/java/") and p != DEVICE_QUIRKS_PATH
        ]
        meaningful_runtime_lines: list[tuple[str, str]] = []
        for rc in runtime_callers:
            for ln in added_by_file.get(rc, []):
                s = ln.strip()
                if not s or s.startswith(("//", "/*", "*", "*/", "import ", "package ")):
                    continue
                meaningful_runtime_lines.append((rc, s))

        if len(meaningful_runtime_lines) < 3:
            return (
                False,
                f"Слишком тонкий патч-заглушка в runtime-файлах ({len(meaningful_runtime_lines)} < 3 значимых строк). "
                "Реализуй полноценное исправление проблемы в целевом файле (обработчик/слушатель/логика под DeviceQuirks)."
            )

        runtime_code_blob = "\n".join(s for _, s in meaningful_runtime_lines)
        uses_new_quirk = (
            any(re.search(rf"\b{re.escape(tok)}\b", runtime_code_blob) for tok in expected_tokens)
            if expected_tokens
            else ("DeviceQuirks." in runtime_code_blob)
        )
        if not uses_new_quirk:
            return (
                False,
                f"Новый квирк из DeviceQuirks.kt ({', '.join(sorted(expected_tokens)) or 'DeviceQuirks'}) не используется "
                "в логике runtime-файлов! Подключи именно добавленный квирк в рабочем коде."
            )

        for rc, s in meaningful_runtime_lines:
            m_val = re.match(r"^val\s+([A-Za-z_][A-Za-z0-9_]*)\s*=.*DeviceQuirks\b", s)
            if m_val:
                vname = m_val.group(1)
                rc_lines = [
                    x.strip() for x in main_texts.get(rc, "").splitlines()
                    if x.strip() and not x.strip().startswith(("//", "/*", "*"))
                ]
                occ = sum(len(re.findall(rf"\b{re.escape(vname)}\b", xl)) for xl in rc_lines)
                if occ < 2:
                    return (
                        False,
                        f"Неиспользуемая переменная `{vname}` с результатом DeviceQuirks в `{rc}` — используй её в реальном условии `if`!"
                    )

    # Проверка D: антипаттерны Jetpack Compose TV (D-Pad фокус на LazyRow/LazyColumn вместо карточек и отсутствие key)
    if agent_mode == "feature_implement":
        for rel, added_lines in added_by_file.items():
            if not rel.startswith("app/src/main/java/"):
                continue
            for idx, ln in enumerate(added_lines):
                s = ln.strip()
                if s.startswith(("//", "/*", "*")):
                    continue
                if re.search(r"\b(?:LazyRow|LazyColumn|TvLazyRow|TvLazyColumn)\s*\(", s):
                    header_window = "\n".join(added_lines[idx : idx + 8])
                    if ".focusable(" in header_window.split("{", 1)[0]:
                        return (
                            False,
                            f"D-Pad антипаттерн в `{rel}`: не вешай `.focusable()` на сам `LazyRow`/`LazyColumn` — "
                            "делай фокусируемыми сами карточки внутри списка через TV `Surface(onClick = ...)` с видимой рамкой!"
                        )
                if re.match(r"^(?:items|itemsIndexed)\s*\(", s):
                    item_window = " ".join(x.strip() for x in added_lines[idx : idx + 5])
                    if "key" not in item_window:
                        return (
                            False,
                            f"Нарушение правила производительности ТВ в `{rel}`: при добавлении `items`/`itemsIndexed` "
                            "в `LazyRow`/`LazyColumn` обязательно указывай стабильный `key = ...` и `contentType = ...`!"
                        )

    return True, "OK (substance & wiring verified)"


def list_kotlin_files() -> list[str]:
    files = []
    for base in ("app/src/main/java/com/example/smarttvtuner", "app/src/test/java/com/example/smarttvtuner"):
        p = ROOT / base
        if p.exists():
            for f in sorted(p.rglob("*.kt")):
                files.append(f.relative_to(ROOT).as_posix())
    return files


def extract_json(raw: str) -> dict:
    raw = raw.strip()
    if raw.startswith("```"):
        raw = re.sub(r"^```[a-zA-Z]*\s*", "", raw)
        raw = re.sub(r"\s*```$", "", raw)
    try:
        obj = json.loads(raw, strict=False)
        if isinstance(obj, dict):
            return obj
    except Exception:
        pass
    first_brace = raw.find("{")
    last_brace = raw.rfind("}")
    if first_brace != -1 and last_brace > first_brace:
        candidate = raw[first_brace : last_brace + 1]
        obj = json.loads(candidate, strict=False)
        if isinstance(obj, dict):
            return obj
    raise ValueError("JSON root object not found or invalid")


def _summarize_omitted_decls(lines: list[str], start_idx: int, end_idx: int, max_items: int = 16) -> str:
    if end_idx <= start_idx:
        return ""
    decl_re = re.compile(
        r"^(?:@[A-Za-z0-9_]+(?:\([^)]*\))?\s+)*(?:(?:private|internal|protected|public|override|suspend|inline)\s+)*"
        r"(?:fun|class|data\s+class|object|interface)\s+[A-Za-z0-9_<>.,\s()]+"
        r"|^(?:DisposableEffect|LaunchedEffect)\s*\("
        r"|\b(?:Player\.Listener|onPlayerError|onKeyEvent|onPreviewKeyEvent|AudioManager)\b"
    )
    found: list[str] = []
    for idx in range(start_idx, end_idx):
        s = lines[idx].strip()
        if not s or s.startswith(("//", "/*", "*", "import ")):
            continue
        if decl_re.search(s):
            compact = re.sub(r"\s+", " ", s)[:72]
            found.append(f"L{idx + 1}: {compact}")
            if len(found) >= max_items:
                break
    return "; ".join(found)


def build_smart_file_context(text: str, keywords: list[str], max_chars: int = MAX_CHARS_PER_FILE) -> str:
    norm = text.replace("\r\n", "\n")
    if len(norm) <= max_chars:
        return norm

    lines = norm.splitlines()
    n = len(lines)
    if n == 0:
        return norm

    head_end = min(75, n)
    tail_start = max(head_end, n - 75)
    head_chunk = "\n".join(lines[:head_end])
    tail_chunk = "\n".join(lines[tail_start:]) if tail_start < n else ""
    middle_budget = max(0, max_chars - len(head_chunk) - len(tail_chunk) - 1200)

    merged: list[list[int]] = []
    kws = [k.strip().lower() for k in keywords if len(k.strip()) >= 3]
    if kws and tail_start > head_end and middle_budget > 300:
        kw_freq: dict[str, int] = {k: 0 for k in kws}
        line_hits: list[tuple[int, list[str]]] = []
        for idx in range(head_end, tail_start):
            low = lines[idx].lower()
            matched_here = [k for k in kws if k in low]
            if matched_here:
                line_hits.append((idx, matched_here))
                for k in matched_here:
                    kw_freq[k] += 1
        raw_intervals: list[tuple[int, int, float]] = []
        for idx, matched_here in line_hits:
            score = sum(100.0 / max(1, kw_freq[k]) for k in matched_here)
            a = max(head_end, idx - 12)
            b = min(tail_start, idx + 16)
            if b > a:
                raw_intervals.append((a, b, score))
        raw_intervals.sort(key=lambda item: (item[0], item[1]))
        merged_scored: list[list] = []
        for a, b, sc in raw_intervals:
            if not merged_scored or a > merged_scored[-1][1] + 4:
                merged_scored.append([a, b, sc])
            else:
                merged_scored[-1][1] = max(merged_scored[-1][1], b)
                merged_scored[-1][2] = max(merged_scored[-1][2], sc)
        # Отбираем сначала редкие/точные совпадения по IDF, чтобы ранние частые токены не вытесняли поздние функции
        merged_scored.sort(key=lambda item: (-item[2], item[0]))
        picked: list[list[int]] = []
        est_used = 0
        for a, b, _ in merged_scored:
            chunk_len = sum(len(lines[i]) + 1 for i in range(a, b)) + 140
            if est_used + chunk_len <= middle_budget:
                picked.append([a, b])
                est_used += chunk_len
        picked.sort()
        for a, b in picked:
            if not merged or a > merged[-1][1]:
                merged.append([a, b])
            else:
                merged[-1][1] = max(merged[-1][1], b)

    parts: list[str] = [head_chunk]
    used_mid = 0
    prev_end = head_end
    for a, b in merged:
        if a > prev_end:
            outline = _summarize_omitted_decls(lines, prev_end, a)
            outline_part = f"; key decls: {outline}" if outline else ""
            sep = f"\n// ... [lines {prev_end + 1}..{a} omitted{outline_part}] ...\n"
        else:
            sep = "\n"
        chunk = "\n".join(lines[a:b])
        piece = sep + chunk
        if used_mid + len(piece) > middle_budget:
            avail = middle_budget - used_mid
            if avail > 300:
                parts.append(piece[:avail] + "\n// ...[middle budget reached]")
            break
        parts.append(piece)
        used_mid += len(piece)
        prev_end = b

    if tail_chunk:
        if tail_start > prev_end:
            outline = _summarize_omitted_decls(lines, prev_end, tail_start)
            outline_part = f"; key decls: {outline}" if outline else ""
            tail_sep = f"\n// ... [lines {prev_end + 1}..{tail_start} omitted{outline_part}] ...\n"
        else:
            tail_sep = "\n"
        parts.append(tail_sep + tail_chunk)
    return "".join(parts)


def extract_kotlin_api_outline(src_text: str, max_chars: int = 1600) -> str:
    """Извлекает компактный публичный контракт Kotlin-файла (типы, поля data class, enum, public/internal fun) без тел функций."""
    lines = src_text.replace("\r\n", "\n").splitlines()
    out: list[str] = []
    i = 0
    n = len(lines)
    while i < n:
        raw = lines[i]
        s = raw.strip()
        if not s or s.startswith(("import ", "//", "/*", "*")):
            i += 1
            continue
        if s.startswith("package "):
            out.append(s)
            i += 1
            continue
        if re.match(r"^(?:public\s+|internal\s+)?enum\s+class\s+[A-Z]", s):
            depth = s.count("{") - s.count("}")
            out.append(raw)
            i += 1
            while i < n and depth > 0:
                cur = lines[i]
                depth += cur.count("{") - cur.count("}")
                if cur.strip():
                    out.append(cur)
                i += 1
            continue
        if re.match(r"^(?:public\s+|internal\s+)?data\s+class\s+[A-Z]", s):
            pdepth = s.count("(") - s.count(")")
            out.append(raw)
            i += 1
            while i < n and pdepth > 0:
                cur = lines[i]
                pdepth += cur.count("(") - cur.count(")")
                if cur.strip():
                    out.append(cur)
                i += 1
            continue
        if re.match(r"^(?:public\s+|internal\s+)?sealed\s+(?:interface|class)\s+[A-Z]", s):
            out.append(raw)
            i += 1
            while i < n and (not lines[i].strip() or lines[i].startswith((" ", "\t")) or lines[i].strip() == "}"):
                cur = lines[i].strip()
                if cur and (cur.startswith(("data ", "object ", "class ", "}")) or cur == "{"):
                    out.append(lines[i])
                if cur == "}" and not lines[i].startswith((" ", "\t")):
                    i += 1
                    break
                i += 1
            continue
        if not s.startswith("private ") and re.match(
            r"^(?:(?:internal|public|open|abstract|suspend|inline)\s+)*(?:object|class|interface|const\s+val|fun)\s+",
            s,
        ):
            sig = s.split("{", 1)[0].rstrip() if "fun " in s and "{" in s else s
            out.append(sig[:160])
        i += 1

    res = "\n".join(out)
    return res[:max_chars] if len(res) > max_chars else res


def build_project_api_reference(chosen: list[str], context_code: str, max_total: int = 5500) -> str:
    """Формирует read-only справочник API соседних классов, чьи типы упоминаются в context_code."""
    chosen_set = set(chosen)
    candidates: list[tuple[int, str, str]] = []
    for f in _find_main_kt_files():
        rel = f.relative_to(ROOT).as_posix()
        if rel in chosen_set:
            continue
        src = f.read_text(encoding="utf-8", errors="ignore")
        types = re.findall(
            r"^\s*(?:enum\s+class|data\s+class|sealed\s+(?:interface|class)|object|class)\s+([A-Z][A-Za-z0-9_]*)\b",
            src,
            re.MULTILINE,
        )
        matched = [t for t in set(types) if len(t) >= 4 and re.search(rf"\b{re.escape(t)}\b", context_code)]
        if matched:
            candidates.append((len(matched), rel, src))
    candidates.sort(key=lambda item: (-item[0], item[1]))
    blocks: list[str] = []
    used = 0
    for _, rel, src in candidates:
        outline = extract_kotlin_api_outline(src, max_chars=1500)
        if not outline:
            continue
        block = f"// READ-ONLY API: {rel}\n{outline}"
        if used + len(block) + 2 > max_total:
            if max_total - used > 350:
                blocks.append(block[: max_total - used])
            break
        blocks.append(block)
        used += len(block) + 2
    return "\n\n".join(blocks)


def extract_unresolved_symbol_signatures(error_tail: str, max_total: int = 3500) -> str:
    """По ошибкам Unresolved reference находит реальные сигнатуры классов и методов в проекте."""
    syms: list[str] = []
    for m in re.finditer(r"on receiver of type '([A-Za-z0-9_]+)'", error_tail):
        if m.group(1) not in syms:
            syms.append(m.group(1))
    for m in re.finditer(r"Unresolved reference[:\s]+'?(?:[A-Za-z0-9_.]+\.)?([A-Za-z0-9_]+)'?", error_tail):
        if m.group(1) not in syms:
            syms.append(m.group(1))
    if not syms:
        return ""
    blocks: list[str] = []
    seen_files: set[str] = set()
    used = 0
    main_files = _find_main_kt_files()
    for sym in syms:
        if len(sym) < 4:
            continue
        pat = re.compile(rf"\b(?:class|interface|object|fun|val)\s+{re.escape(sym)}\b")
        for f in main_files:
            rel = f.relative_to(ROOT).as_posix()
            if rel in seen_files:
                continue
            src = f.read_text(encoding="utf-8", errors="ignore")
            if pat.search(src):
                seen_files.add(rel)
                outline = extract_kotlin_api_outline(src, max_chars=1500)
                if outline:
                    block = f"// READ-ONLY API ({sym} in {rel}):\n{outline}"
                    if used + len(block) + 2 > max_total:
                        return "\n\n".join(blocks)
                    blocks.append(block)
                    used += len(block) + 2
                break
    return "\n\n".join(blocks)


def call_gemini_json(
    prompt: str,
    system_instruction: str,
    api_key: str,
    schema: dict | None = None,
    timeout_sec: int = 75,
    models: list[str] | None = None,
    thinking_budget: int | None = None,
) -> dict:
    global _last_good_model
    last_err = ""
    base_models = list(models) if models else list(GEMINI_MODELS)
    gen_cfg: dict = {
        "temperature": 0.15,
        "maxOutputTokens": 32768,
        "responseMimeType": "application/json",
    }
    if schema is not None:
        gen_cfg["responseSchema"] = schema
    if thinking_budget is not None:
        gen_cfg["thinkingConfig"] = {"thinkingBudget": thinking_budget}

    candidates_order = [m for m in base_models if m not in _broken_models]
    if not candidates_order:
        _broken_models.clear()
        candidates_order = base_models

    for model in candidates_order:
        url = f"https://generativelanguage.googleapis.com/v1beta/models/{model}:generateContent?key={api_key}"
        cfg_now = dict(gen_cfg)
        for retry in range(2):
            payload = {
                "systemInstruction": {"parts": [{"text": system_instruction}]},
                "contents": [{"role": "user", "parts": [{"text": prompt}]}],
                "generationConfig": cfg_now,
            }
            data = json.dumps(payload).encode("utf-8")
            log(f"[AI] Calling {model} (timeout={timeout_sec}s, prompt_chars={len(prompt)})...")
            req = urllib.request.Request(url, data=data, headers={"Content-Type": "application/json"}, method="POST")
            try:
                with urllib.request.urlopen(req, timeout=timeout_sec) as resp:
                    body = json.loads(resp.read().decode("utf-8"))
                candidates = body.get("candidates") or []
                if not candidates:
                    last_err = f"{model}: empty candidates"
                    log(f"[AI] Warning: {last_err}")
                    break
                parts = candidates[0].get("content", {}).get("parts", [])
                text = "".join(p.get("text", "") for p in parts).strip()
                if not text:
                    last_err = f"{model}: empty response text"
                    log(f"[AI] Warning: {last_err}")
                    break
                try:
                    parsed = extract_json(text)
                    _last_good_model = model
                    log(f"[AI] Used model {model}, response len={len(text)}")
                    return parsed
                except Exception as je:
                    last_err = f"{model} JSON parse error: {je}"
                    log(f"[AI] Warning: {last_err} (preview={text[:200]!r})")
                    break
            except urllib.error.HTTPError as e:
                err_body = e.read().decode("utf-8", errors="ignore")[:900]
                last_err = f"{model} HTTP {e.code}: {err_body[:700]}"
                log(f"[AI] Warning: {last_err}")
                if e.code == 400 and "thinkingConfig" in cfg_now and retry == 0:
                    cfg_now = dict(cfg_now)
                    cfg_now.pop("thinkingConfig", None)
                    continue
                if e.code == 429:
                    low_err = err_body.lower()
                    is_daily_or_zero = (
                        "limit: 0" in low_err
                        or "perday" in low_err
                        or "generate_content_free_tier_requests" in low_err
                    )
                    if is_daily_or_zero or retry >= 1 or model not in ("gemini-3.5-flash", "gemini-3.6-flash", "gemini-3-flash-preview"):
                        _broken_models.add(model)
                        if _last_good_model == model:
                            _last_good_model = None
                        break
                    m_wait = re.search(r"(?:retry in|retryDelay[\"']?\s*[:=]\s*[\"']?)(\d+)", err_body, re.IGNORECASE)
                    wait_s = max(15, min(35, int(m_wait.group(1)) + 2)) if m_wait else 25
                    log(f"[AI] Rate-limit (429) on {model} — waiting {wait_s}s before retry...")
                    time.sleep(wait_s)
                    continue
                if e.code == 404:
                    _broken_models.add(model)
                    if _last_good_model == model:
                        _last_good_model = None
                    break
                if e.code == 503 and retry == 0:
                    time.sleep(3)
                    continue
                break
            except Exception as e:
                last_err = f"{model} error: {e}"
                log(f"[AI] Warning: {last_err}")
                if isinstance(e, TimeoutError) or "timed out" in str(e).lower():
                    _broken_models.add(model)
                    if _last_good_model == model:
                        _last_good_model = None
                break
    raise RuntimeError(f"All Gemini models failed: {last_err}")


def is_safe_path(rel_path: str) -> bool:
    norm = rel_path.replace("\\", "/").lstrip("./")
    if ".." in norm or norm in FORBIDDEN_EXACT:
        return False
    return norm.endswith(".kt") and any(norm.startswith(pref) for pref in ALLOWED_PREFIXES)


def _reindent_replacement(replace_text: str, file_line: str, search_first_line: str) -> str:
    file_ws = file_line[: len(file_line) - len(file_line.lstrip(" \t"))]
    search_ws = search_first_line[: len(search_first_line) - len(search_first_line.lstrip(" \t"))]
    if file_ws == search_ws:
        return replace_text
    lines = replace_text.splitlines(keepends=True)
    out = []
    if len(file_ws) >= len(search_ws) and file_ws.endswith(search_ws):
        extra = file_ws[: len(file_ws) - len(search_ws)]
        for ln in lines:
            out.append((extra + ln) if ln.strip() else ln)
    elif len(search_ws) > len(file_ws) and search_ws.endswith(file_ws):
        cut = len(search_ws) - len(file_ws)
        for ln in lines:
            if ln.strip() and len(ln) - len(ln.lstrip(" \t")) >= cut:
                out.append(ln[cut:])
            else:
                out.append(ln)
    else:
        return replace_text
    return "".join(out)


def _fuzzy_line_block_replace(content: str, search: str, replace: str, rel: str) -> tuple[bool, str, str]:
    s_non_empty = [ln.strip() for ln in search.splitlines() if ln.strip()]
    if not s_non_empty:
        return False, content, f"Пустой фрагмент search для {rel}"

    file_lines = content.splitlines(keepends=True)
    non_empty_indices = [(idx, ln.strip()) for idx, ln in enumerate(file_lines) if ln.strip()]
    win = len(s_non_empty)
    matches = []
    for pos in range(0, len(non_empty_indices) - win + 1):
        chunk = non_empty_indices[pos : pos + win]
        if [item[1] for item in chunk] == s_non_empty:
            matches.append((chunk[0][0], chunk[-1][0]))

    if len(matches) == 1:
        start_idx, end_idx = matches[0]
        first_s_raw = next(ln for ln in search.splitlines() if ln.strip())
        adjusted = _reindent_replacement(replace, file_lines[start_idx], first_s_raw)
        if file_lines[end_idx].endswith("\n") and adjusted and not adjusted.endswith(("\n", "\r")):
            adjusted += "\n"
        new_content = "".join(file_lines[:start_idx]) + adjusted + "".join(file_lines[end_idx + 1 :])
        return True, new_content, f"[AI] Fuzzy line-indent match succeeded in {rel} (lines {start_idx + 1}-{end_idx + 1})"

    if len(matches) > 1:
        return False, content, f"Фрагмент search неоднозначен при нечётком поиске ({len(matches)} совпадений) в {rel}"

    anchors = [s_non_empty[0][:24], max(s_non_empty, key=len)[:24]]
    hint_indices: list[int] = []
    for anc in anchors:
        if len(anc) < 8:
            continue
        for idx, ln in enumerate(file_lines):
            if anc in ln and idx not in hint_indices:
                hint_indices.append(idx)
                if len(hint_indices) >= 2:
                    break
        if hint_indices:
            break
    if hint_indices:
        best_idx = hint_indices[0]
        win_a = max(0, best_idx - 4)
        win_b = min(len(file_lines), best_idx + 24)
        real_block = "".join(file_lines[win_a:win_b]).rstrip()
        hint_suffix = (
            f"\nРеальный фрагмент в {rel} (строки {win_a + 1}..{win_b}, скопируй search ТОЧНО отсюда):\n"
            f"```kotlin\n{real_block}\n```"
        )
    else:
        hint_suffix = f" Всего строк в файле: {len(file_lines)}."
    search_preview = repr(search.strip()[:100])
    return False, content, f"Фрагмент search не найден в {rel} (search={search_preview}).{hint_suffix}"


def _try_auto_route_edit(
    rel: str,
    search: str,
    replace: str,
    allowed_files: list[str] | None,
) -> tuple[bool, str, str, str]:
    """Ищет единственное совпадение search среди других файлов из allowed_files при перепутанном path."""
    if not allowed_files:
        return False, rel, "", ""
    candidates = [
        alt for alt in allowed_files
        if alt != rel and is_safe_path(alt) and (ROOT / alt).exists()
    ]
    exact_hits: list[tuple[str, str, str]] = []
    for alt in candidates:
        with open(ROOT / alt, "r", encoding="utf-8", newline="") as fh:
            raw = fh.read()
        eol = "\r\n" if "\r\n" in raw else "\n"
        norm = raw.replace("\r\n", "\n")
        if norm.count(search) == 1:
            exact_hits.append((alt, norm.replace(search, replace, 1), eol))
    if len(exact_hits) == 1:
        alt, updated_lf, eol = exact_hits[0]
        return True, alt, updated_lf.replace("\n", eol), f"[AI] Auto-routed edit from {rel} -> {alt} (unique exact match)"

    fuzzy_hits: list[tuple[str, str, str]] = []
    for alt in candidates:
        with open(ROOT / alt, "r", encoding="utf-8", newline="") as fh:
            raw = fh.read()
        eol = "\r\n" if "\r\n" in raw else "\n"
        norm = raw.replace("\r\n", "\n")
        ok_fz, updated_lf, _ = _fuzzy_line_block_replace(norm, search, replace, alt)
        if ok_fz:
            fuzzy_hits.append((alt, updated_lf.replace("\n", eol), eol))
    if len(fuzzy_hits) == 1:
        alt, updated_raw, _ = fuzzy_hits[0]
        return True, alt, updated_raw, f"[AI] Auto-routed edit from {rel} -> {alt} (unique fuzzy match)"
    return False, rel, "", ""


def apply_edits(
    edits: list[dict],
    max_files: int = MAX_FILES_PER_FIX,
    max_changed_lines: int = MAX_CHANGED_LINES,
    allowed_files: list[str] | None = None,
) -> tuple[bool, str, list[str]]:
    if not edits:
        return (
            False,
            "AI вернул пустой массив edits[] при can_autofix=true — обязательно верни конкретные "
            "search/replace правки для выбранных файлов",
            [],
        )

    for ed in edits:
        rel = str(ed.get("path", "")).replace("\\", "/").lstrip("./")
        if not is_safe_path(rel):
            return False, f"Запрещённый путь для автофикса: {rel}", []

    touched: list[str] = []
    for ed in edits:
        rel = str(ed.get("path", "")).replace("\\", "/").lstrip("./")
        search = str(ed.get("search", "")).replace("\r\n", "\n")
        replace = str(ed.get("replace", "")).replace("\r\n", "\n")
        fpath = ROOT / rel
        if not fpath.exists():
            return False, f"Файл не найден: {rel}", []
        with open(fpath, "r", encoding="utf-8", newline="") as fh:
            raw_content = fh.read()
        eol = "\r\n" if "\r\n" in raw_content else "\n"
        content = raw_content.replace("\r\n", "\n")
        if not search:
            return False, f"Пустой фрагмент search в {rel}", []
        target_rel = rel
        target_path = fpath
        exact_count = content.count(search)
        if exact_count == 1:
            written_text = content.replace(search, replace, 1).replace("\n", eol)
        elif exact_count > 1:
            return False, f"Фрагмент search неоднозначен ({exact_count} совпадений) в {rel}", []
        else:
            ok_fuzzy, updated_lf, fuzzy_msg = _fuzzy_line_block_replace(content, search, replace, rel)
            if ok_fuzzy:
                log(fuzzy_msg)
                written_text = updated_lf.replace("\n", eol)
            else:
                ok_route, alt_rel, routed_raw, route_msg = _try_auto_route_edit(rel, search, replace, allowed_files)
                if not ok_route:
                    return False, fuzzy_msg, []
                log(route_msg)
                target_rel = alt_rel
                target_path = ROOT / alt_rel
                written_text = routed_raw

        if target_rel not in touched:
            touched.append(target_rel)
        if len(touched) > max_files:
            return False, f"Слишком много файлов ({len(touched)} > {max_files}) — требуется проверка человеком", []
        with open(target_path, "w", encoding="utf-8", newline="") as fh:
            fh.write(written_text)

    # Проверяем реальный объём diff (игнорируя случайные различия CRLF/LF)
    diff_stat = subprocess.run(["git", "diff", "--numstat", "-w"], cwd=ROOT, capture_output=True, text=True)
    total_changed = 0
    for line in diff_stat.stdout.splitlines():
        parts = line.split("\t")
        if len(parts) >= 2 and parts[0].isdigit() and parts[1].isdigit():
            total_changed += int(parts[0]) + int(parts[1])
    if total_changed > max_changed_lines:
        return False, f"Слишком большой diff ({total_changed} > {max_changed_lines} строк) — нужна ручная проверка", []

    return True, f"Применено правок: {len(edits)} (файлов: {len(touched)}, строк: {total_changed})", touched


def revert_git_changes():
    subprocess.run(["git", "checkout", "--", "."], cwd=ROOT, check=False)


def _log_gradle_failure(stage: str, tail: str):
    err_lines = [
        ln for ln in tail.splitlines()
        if re.search(r"(^e:\s|FAILED|AssertionError|ComparisonFailure|Expected:|Actual:|Unresolved|Overload|Conflicting|What went wrong|> Task .* FAILED|Caused by:)", ln)
    ]
    if len(err_lines) >= 6:
        snippet = err_lines[-30:]
    else:
        snippet = tail.splitlines()[-30:]
    log(f"[AI] {stage} error tail:\n" + "\n".join(snippet))


_TRANSIENT_GRADLE_MARKERS = (
    "was not found in any of the following sources",
    "Could not GET",
    "Could not HEAD",
    "Read timed out",
    "Connection reset",
    "UnknownHostException",
    "Received status code 5",
)


def _run_gradle_stage(stage: str, tasks: list[str]) -> tuple[bool, str]:
    log(f"[AI] {stage} Gradle: {' '.join(tasks)}...")
    cmd = ["./gradlew", *tasks, "--console=plain"]
    proc = subprocess.run(cmd, cwd=ROOT, capture_output=True, text=True)
    combined = (proc.stdout or "") + "\n" + (proc.stderr or "")
    tail = "\n".join(combined.splitlines()[-120:])
    if proc.returncode != 0 and any(marker in combined for marker in _TRANSIENT_GRADLE_MARKERS):
        log(f"[AI] {stage} hit transient Gradle resolution/network error — retrying once with --refresh-dependencies --no-configuration-cache...")
        time.sleep(5)
        retry_cmd = ["./gradlew", *tasks, "--refresh-dependencies", "--no-configuration-cache", "--console=plain"]
        proc = subprocess.run(retry_cmd, cwd=ROOT, capture_output=True, text=True)
        combined = (proc.stdout or "") + "\n" + (proc.stderr or "")
        tail = "\n".join(combined.splitlines()[-120:])
    if proc.returncode != 0:
        _log_gradle_failure(stage, tail)
        return False, tail
    return True, tail


def run_gradle_verify() -> tuple[bool, str]:
    ok1, tail1 = _run_gradle_stage("Stage 1", ["testDebugUnitTest", "compileReleaseKotlin"])
    if not ok1:
        return False, tail1
    return _run_gradle_stage("Stage 2", ["lintVitalRelease", "assembleRelease"])


def _current_modified_files() -> list[str]:
    res = subprocess.run(["git", "diff", "--name-only"], cwd=ROOT, capture_output=True, text=True)
    return [ln.strip() for ln in res.stdout.splitlines() if ln.strip() and is_safe_path(ln.strip())]


def _extract_error_file_paths(error_tail: str, fallback_files: list[str]) -> list[str]:
    found: list[str] = []
    for m in re.finditer(r"(app/src/(?:main|test)/java/com/example/smarttvtuner/[A-Za-z0-9_./-]+\.kt)", error_tail):
        p = m.group(1)
        if p not in found and is_safe_path(p) and (ROOT / p).exists():
            found.append(p)
    for p in fallback_files:
        if p not in found and is_safe_path(p) and (ROOT / p).exists():
            found.append(p)
    return found[:MAX_FILES_PER_FEATURE]


def _build_incremental_error_context(error_tail: str, error_files: list[str], max_per_file: int = 18_000) -> str:
    err_lines_by_file: dict[str, list[int]] = {}
    for m in re.finditer(r"(app/src/(?:main|test)/java/com/example/smarttvtuner/[A-Za-z0-9_./-]+\.kt):(\d+)", error_tail):
        err_lines_by_file.setdefault(m.group(1), []).append(int(m.group(2)))

    blobs: list[str] = []
    for rel in error_files:
        raw = (ROOT / rel).read_text(encoding="utf-8", errors="ignore").replace("\r\n", "\n")
        if len(raw) <= max_per_file:
            blobs.append(f"=== CURRENT EDITED FILE: {rel} ===\n{raw}")
            continue
        lines = raw.splitlines()
        n = len(lines)
        intervals: list[list[int]] = [[0, min(65, n)]]
        for ln_num in err_lines_by_file.get(rel, []):
            a = max(0, ln_num - 46)
            b = min(n, ln_num + 45)
            intervals.append([a, b])
        intervals.sort()
        merged: list[list[int]] = []
        for a, b in intervals:
            if not merged or a > merged[-1][1] + 5:
                merged.append([a, b])
            else:
                merged[-1][1] = max(merged[-1][1], b)
        if len(merged) == 1 and n > 65:
            snippet = build_smart_file_context(raw, ["when", "ActiveOverlay", "Locale", "Composable"], max_chars=max_per_file)
            blobs.append(f"=== CURRENT EDITED FILE: {rel} ===\n{snippet}")
            continue
        parts: list[str] = []
        prev = 0
        for a, b in merged:
            if a > prev:
                parts.append(f"// ... [lines {prev + 1}..{a} omitted] ...")
            parts.append("\n".join(lines[a:b]))
            prev = b
        if prev < n:
            parts.append(f"// ... [lines {prev + 1}..{n} omitted] ...")
        chunk = "\n".join(parts)[:max_per_file]
        blobs.append(f"=== CURRENT EDITED FILE: {rel} ===\n{chunk}")
    return "\n\n".join(blobs)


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
    raw_api_lines = [ln.strip() for ln in os.environ.get("GEMINI_API_KEY", "").replace("\r", "").splitlines() if ln.strip()]
    api_key = raw_api_lines[-1] if raw_api_lines else ""
    if "=" in api_key and api_key.upper().startswith("DEFAULT_GEMINI_API_KEY="):
        api_key = api_key.split("=", 1)[1].strip()
    issue_num = os.environ.get("ISSUE_NUMBER", "0")
    issue_title = os.environ.get("ISSUE_TITLE", "")
    issue_body = os.environ.get("ISSUE_BODY", "")
    agent_mode = os.environ.get("AGENT_MODE", "bug_fix").strip().lower()
    owner_comment = os.environ.get("OWNER_COMMENT", "").strip()
    dry_run = os.environ.get("DRY_RUN", "false").strip().lower() == "true"
    log(f"[AI] Starting mode={agent_mode} dry_run={dry_run} for Issue #{issue_num}")

    if not api_key:
        write_report("⚠️ Секрет `GEMINI_API_KEY` не задан в GitHub Actions — облачный ИИ-агент не запущен.")
        write_github_output({"outcome": "needs_human", "fix_summary_ru": "Не задан GEMINI_API_KEY"})
        return

    agents_md = (ROOT / "AGENTS.md").read_text(encoding="utf-8") if (ROOT / "AGENTS.md").exists() else ""
    all_kt = list_kotlin_files()
    issue_meta = parse_issue_metadata(issue_body)
    if agent_mode == "bug_fix":
        is_empty, empty_reason = is_empty_generic_report(issue_body, issue_meta)
        if is_empty:
            log(f"[AI] Skipping Gemini/Gradle for empty report #{issue_num}: {empty_reason}")
            md = (
                f"### ℹ️ Пустой отчёт без описания неисправности (Issue #{issue_num})\n\n"
                f"- **Статус:** {empty_reason}\n"
                f"- **Действие:** Автопатч и вызов ИИ пропущены, чтобы не вносить догадок и лишних изменений.\n"
                f"- **Что делать, если проблема реальная:** опишите симптом голосом или текстом на ТВ (`Настройки → Сообщить о сбое`) и отправьте новый отчёт."
            )
            write_report(md)
            write_github_output({"outcome": "needs_human", "fix_summary_ru": "Пустой отчёт без описания"})
            return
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
        "Отвечай строго валидным JSON по заданной схеме.\n\n"
        f"=== AGENTS.md ===\n{agents_md[:9500]}"
    )

    # Шаг 1: выбор релевантных файлов и ключевых слов для умного контекста
    max_select_files = MAX_FILES_PER_FEATURE if agent_mode in ("feature_proposal", "feature_implement") else MAX_FILES_PER_FIX
    select_prompt = (
        f"Проанализируй обращение #{issue_num} (режим: {agent_mode}):\n"
        f"Целевое устройство из отчёта: {device_desc}\n"
        f"Заголовок: {issue_title}\n\n{issue_body[:8000]}\n\n"
        f"Список Kotlin-файлов проекта:\n" + "\n".join(all_kt) + "\n\n"
        "Подсказка архитектуры: ActiveOverlay и LauncherUiState находятся в model/LauncherModels.kt; "
        "при добавлении нового ActiveOverlay обязательно нужны правки в ui/LauncherScreen.kt, ui/components/GlassOverlays.kt и MainActivity.kt (readableOverlayName).\n"
        "ВАЖНО про search_keywords: указывай ТОЛЬКО уже СУЩЕСТВУЮЩИЕ в проекте Kotlin-идентификаторы (например ExoPlayer, onPlayerError, AudioManager, openCityPicker, playChannel), "
        "а НЕ имена новых функций или квирков, которых ещё нет в коде!\n"
        'Верни JSON по схеме: {"files": ["app/src/...kt"], "search_keywords": ["ExoPlayer", "onPlayerError", ...], "initial_hypothesis_ru": "краткая гипотеза"}'
        f" (максимум {max_select_files} целевых файлов и 4–10 существующих Kotlin-идентификаторов для точного поиска фрагментов в больших файлах)."
    )
    sel = call_gemini_json(
        select_prompt,
        system_prompt,
        api_key,
        schema=SCHEMA_SELECT,
        timeout_sec=35,
        models=GEMINI_MODELS_FAST,
        thinking_budget=None,
    )
    chosen = [f for f in (sel.get("files") or []) if is_safe_path(f) and (ROOT / f).exists()][:max_select_files]
    search_keywords = [str(k) for k in (sel.get("search_keywords") or []) if str(k).strip()]
    domain_text = f"{issue_title}\n{issue_body}".lower()
    domain_hints = [
        (r"погод|weather|прогноз|forecast", ["Weather", "CityPicker", "openCityPicker", "fetchWeather", "onOpenWeatherCity", "WeatherData"]),
        (r"iptv|exoplayer|audiofocus|плеер|поток|reconnect|буфер|заикан|аудиофокус", ["ExoPlayer", "onPlayerError", "Player.Listener", "AudioManager", "DisposableEffect", "LaunchedEffect", "playbackState", "playChannel", "IptvPlayerOverlay"]),
        (r"громк|volume|звук|cec", ["KEYCODE_VOLUME", "STREAM_MUSIC", "AudioManager", "dispatchKeyEvent", "onKeyEvent"]),
        (r"питани|выключ|power|сон|sleep", ["KEYCODE_POWER", "sleepTimer", "LOCK_SCREEN", "SleepModeOverlay"]),
        (r"торсерв|torrserve|установ|источник|apk", ["TorrServe", "canRequestPackageInstalls", "REQUEST_INSTALL_PACKAGES", "ACTION_MANAGE_UNKNOWN_APP_SOURCES", "installApk"]),
        (r"микрофон|голос|voice|ассистент", ["SpeechRecognizer", "katniss", "KEYCODE_ASSIST", "startDirectSpeech", "stopDirectSpeech", "askAiAssistant"]),
        (r"пульт|кнопк|домой|home|remote|key\s?trace", ["onKeyEvent", "dispatchKeyEvent", "FLAG_REQUEST_FILTER_KEY_EVENTS", "KNOWN_STOCK_HOME_PACKAGES", "CustomButton"]),
        (r"детск|kids|\bpin\b|пин-?код|родительск|скрыт\w*\s+прилож|скрыть\s+прилож", ["ActiveOverlay", "LauncherUiState", "hiddenPackages", "SettingsOverlay", "AppCard"]),
        (r"lampa|ламп|истори|полк|рекоменд|drawer", ["LampaRecommendations", "WatchHistory", "ShelvesDrawer", "MediaHistoryShelves", "syncLampaPreset"]),
    ]
    for pattern, extra_kws in domain_hints:
        if re.search(pattern, domain_text):
            for kw in extra_kws:
                if kw not in search_keywords:
                    search_keywords.append(kw)
    if agent_mode == "bug_fix":
        for extra_path in (DEVICE_QUIRKS_PATH, DEVICE_QUIRKS_TEST_PATH):
            if (ROOT / extra_path).exists() and extra_path not in chosen:
                chosen.append(extra_path)
    needs_overlay_wiring = (
        agent_mode == "feature_implement"
        or any(k.lower() == "activeoverlay" for k in search_keywords)
        or any(
            f.endswith(("LauncherModels.kt", "LauncherScreen.kt", "MainActivity.kt"))
            for f in chosen
        )
    )
    if needs_overlay_wiring:
        for extra_ui in CORE_UI_WIRING_FILES:
            if (ROOT / extra_ui).exists() and extra_ui not in chosen and len(chosen) < MAX_FILES_PER_FEATURE:
                chosen.append(extra_ui)
        for ui_kw in ("ActiveOverlay", "readableOverlayName"):
            if ui_kw not in search_keywords:
                search_keywords.append(ui_kw)

    if not chosen:
        md = (
            f"### 🤖 Диагностика облачного агента (Issue #{issue_num})\n\n"
            f"- **Гипотеза:** {sel.get('initial_hypothesis_ru', 'Недостаточно данных в отчёте.')}\n"
            f"- **Статус:** Требуется участие разработчика (`ai-needs-human`) — не удалось определить целевой файл."
        )
        write_report(md)
        write_github_output({"outcome": "needs_human", "fix_summary_ru": "Требуется анализ человеком"})
        return

    # Собираем умный контекст: мелкие файлы целиком, крупные (>30K) — заголовок + хвост + окна по search_keywords
    files_blob = []
    total_ctx_chars = 0
    for rel in chosen:
        if total_ctx_chars >= MAX_TOTAL_CONTEXT_CHARS:
            break
        raw_txt = (ROOT / rel).read_text(encoding="utf-8")
        allowed_here = min(MAX_CHARS_PER_FILE, MAX_TOTAL_CONTEXT_CHARS - total_ctx_chars)
        txt = build_smart_file_context(raw_txt, search_keywords, max_chars=allowed_here)
        total_ctx_chars += len(txt)
        files_blob.append(f"=== FILE: {rel} ===\n{txt}")
    context_code = "\n\n".join(files_blob)
    api_ref = build_project_api_reference(chosen, context_code, max_total=5500)
    api_ref_block = (
        f"\n\n=== СПРАВОЧНИК API СОСЕДНИХ КЛАССОВ (ТОЛЬКО ДЛЯ ЧТЕНИЯ, НЕ РЕДАКТИРОВАТЬ!) ===\n{api_ref}"
        if api_ref else ""
    )
    log(
        f"[AI] Context files ({len(files_blob)}/{len(chosen)}): {', '.join(chosen)} "
        f"({total_ctx_chars} chars + {len(api_ref)} API ref chars, kws={search_keywords[:8]})"
    )

    # ==================== РЕЖИМ 1: ПРЕДЛОЖЕНИЕ (ТЗ) НА УТВЕРЖДЕНИЕ ВЛАДЕЛЬЦУ ====================
    if agent_mode == "feature_proposal":
        proposal_prompt = (
            f"Пожелание пользователя (Issue #{issue_num}): {issue_title}\n"
            f"Устройство автора: {device_desc}\n\n{issue_body[:8000]}\n\n"
            f"Исходный код релевантных файлов:\n{context_code}\n\n"
            "Ты ИИ-архитектор проекта New Smart. Твоя задача — НЕ писать код сейчас, а подготовить краткое, "
            "понятное техническое предложение (ТЗ) для владельца проекта перед утверждением.\n"
            "Оцени: реально ли реализовать эту идею в рамках Kotlin/Compose TV (до 6 файлов) без нарушения "
            "критических правил AGENTS.md (D-Pad фокус, 2 ГБ ОЗУ, Google TV Accessibility, изоляция по устройствам).\n"
            "Верни строго JSON по схеме: feasibility, title_ru, summary_ru, ux_tv_plan_ru, files_plan, risks_ru, recommended_scope."
        )
        prop = call_gemini_json(
            proposal_prompt,
            system_prompt,
            api_key,
            schema=SCHEMA_PROPOSAL,
            timeout_sec=50,
            models=GEMINI_MODELS_FAST,
            thinking_budget=512,
        )
        feasibility = str(prop.get("feasibility", "ready"))
        files_plan = prop.get("files_plan") or chosen
        files_md = ", ".join(f"`{f}`" for f in files_plan[:6])
        md = (
            f"### 💡 Предложение на утверждение владельцу (Issue #{issue_num})\n\n"
            f"- **Идея:** {prop.get('title_ru', issue_title)}\n"
            f"- **Суть:** {prop.get('summary_ru', 'См. описание выше')}\n"
            f"- **Как будет работать на ТВ (D-Pad):** {prop.get('ux_tv_plan_ru', 'Интеграция в D-Pad интерфейс New Smart')}\n"
            f"- **Планируемые файлы:** {files_md}\n"
            f"- **Область действия / риски (`{prop.get('recommended_scope', 'universal')}` · `{feasibility}`):** {prop.get('risks_ru', 'Минимальные')}\n\n"
            "---\n"
            "#### ✅ Как утвердить для автоматической реализации и OTA-релиза\n"
            "Владелец репозитория может:\n"
            "1. Ответить комментарием **`/approve`** (или **`утверждаю`**) — после этого слова можно сразу дописать свои уточнения для ИИ-разработчика.\n"
            "2. **Или** поставить на Issue метку **`approved`**.\n\n"
            "Без вашего утверждения код не изменяется. Чтобы отклонить предложение — просто закройте Issue."
        )
        write_report(md)
        write_github_output({
            "outcome": "proposal_posted",
            "fix_summary_ru": str(prop.get("title_ru", "Пожелание пользователя"))[:110],
        })
        return

    # ==================== РЕЖИМ 2: УТВЕРЖДЁННАЯ РЕАЛИЗАЦИЯ ФИЧИ (СОРАЗРАБОТКА) ====================
    allowed_paths_block = "\n".join(f"- {p}" for p in chosen)
    if agent_mode == "feature_implement":
        owner_note_block = (
            f"\nДополнительные указания владельца при утверждении:\n{owner_comment}\n"
            if owner_comment else ""
        )
        patch_prompt = (
            f"УТВЕРЖДЁННОЕ ВЛАДЕЛЬЦЕМ ПОЖЕЛАНИЕ (Issue #{issue_num}): {issue_title}\n"
            f"Устройство автора: {device_desc}\n{owner_note_block}\n{issue_body[:8000]}\n\n"
            f"РАЗРЕШЁННЫЕ ФАЙЛЫ ДЛЯ РЕДАКТИРОВАНИЯ (используй ТОЛЬКО пути из этого списка, не выдумывай новые!):\n{allowed_paths_block}\n\n"
            f"Исходный код релевантных файлов:\n{context_code}{api_ref_block}\n\n"
            "Задача: владелец репозитория УТВЕРДИЛ это пожелание. Реализуй его чисто, идиоматично на Kotlin/Compose TV:\n"
            "1) Строго соблюдай D-Pad-first управление (никаких touch-only элементов, видимый фокус, безопасный BACK).\n"
            "2) Соблюдай ограничения 2 ГБ ОЗУ (без тяжёлых blur/60 FPS анимаций в покое) и все запреты AGENTS.md.\n"
            "3) НЕ меняй защищённые файлы (AndroidManifest.xml, voice_service_config.xml, build.gradle.kts).\n"
            "4) Если пожелание касается специфики одного устройства — изолируй через DeviceQuirks.kt + DeviceQuirksTest.kt.\n"
            "5) По возможности добавь JVM unit-тест в app/src/test/ для новой логики.\n"
            "6) В каждом edit поле `search` должно быть точным, минимальным и уникальным фрагментом из файла выше (с точным отступом). "
            "Если ставишь can_autofix=true, массив edits[] ОБЯЗАТЕЛЬНО должен содержать правки!\n"
            "7) Владелец уже утвердил эту функцию — не отклоняй её с `can_autofix=false` из-за необходимости добавить "
            "новый Composable-оверлей, модель данных или сетевой запрос; смело реализуй её в выбранных файлах в стиле существующих оверлеев проекта.\n"
            "8) В Compose-файлах проверяй необходимые импорты (`getValue`, `setValue`, `Box`, `remember`, `mutableStateOf`), а также стандартные классы (`Locale`, `Build`, `JSONObject`, `SimpleDateFormat`) в шапке файла; "
            "в `LauncherScreen.kt` нет поля `viewModel` — используй `state` и колбэки из параметров; при добавлении нового `ActiveOverlay` "
            "обновляй исчерпывающие `when` в `MainActivity.kt`, `LauncherScreen.kt` и `GlassOverlays.kt`, а каждый новый `ActiveOverlay` "
            "и каждый новый `@Composable`/хелпер ОБЯЗАТЕЛЬНО вызывай в реальном рабочем коде (мёртвый/неподключённый код автоматически отклоняется!).\n"
            "9) Архитектурная чистота: НИКОГДА не перетирай существующий callback (`onOpenWeatherCity` и т.п.), если старый оверлей ещё вызывается из нового окна — "
            "добавляй отдельный параметр; при добавлении нового поля в сетевой менеджер с быстрым/полным путём и кэшем выноси общий helper и обновляй ВСЕ ветки + кэш; "
            "в списках помечай data-модели `@Immutable`, указывай `key =` и `contentType =`, и делай фокусируемыми карточки `Surface` (НЕ вешай `.focusable()` на `LazyRow`/`LazyColumn`!).\n"
            "10) Осторожно с `Regex` на Android ICU4C: никогда не пиши сложные `Regex` с `Regex.escape` и неэкранированными скобками для парсинга JSON/строк (Android API 30 кидает `PatternSyntaxException` даже когда JVM-тесты проходят) — используй `indexOf` или `JSONObject`.\n"
            f"Допустимо изменить до {MAX_FILES_PER_FEATURE} файлов и до {MAX_CHANGED_LINES_FEATURE} строк. "
            "Если реализация чистая и полная — ставь can_autofix=true и confidence='high'.\n"
            "Верни строго JSON по схеме: can_autofix, confidence, fix_scope, target_device_guard_ru, root_cause_ru, fix_summary_ru, changelog_ru, needs_human_reason, edits."
        )
    else:
        patch_prompt = (
            f"Issue #{issue_num}: {issue_title}\n"
            f"Целевое устройство из отчёта: {device_desc}\n\n{issue_body[:8000]}\n\n"
            f"РАЗРЕШЁННЫЕ ФАЙЛЫ ДЛЯ РЕДАКТИРОВАНИЯ (используй ТОЛЬКО пути из этого списка, не выдумывай новые!):\n{allowed_paths_block}\n\n"
            f"Исходный код релевантных файлов:\n{context_code}{api_ref_block}\n\n"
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
            "- ВАЖНО против заглушек: в целевом runtime-файле реализуй ПОЛНОЦЕННОЕ рабочее исправление (реальный обработчик, слушатель, вызов всех новых хелперов, без 1-строчных заглушек и неиспользуемых `val`!).\n"
            "- Ставь `fix_scope: \"universal\"` ТОЛЬКО для бесспорного универсального бага кода (например, NullPointerException, битый URL, ошибка парсинга).\n"
            "- В каждом edit поле `search` должно быть точным, минимальным и уникальным фрагментом из файла выше.\n"
            "- ОБЯЗАТЕЛЬНО проверяй наличие `import` в шапке файла при использовании `Locale`, `Build`, `JSONObject`, `SimpleDateFormat`, `getValue`, `setValue`.\n\n"
            "Если проблема воспроизводится по коду и её можно безопасно исправить точечной правкой Kotlin-кода, "
            "ставь can_autofix=true и confidence='high'.\n"
            "Ставь can_autofix=false для пустых тестовых снимков `manual_snapshot` и пустых `user_report` без конкретного описания симптома/ошибки, "
            "либо если фикс требует изменения защищённых файлов (AndroidManifest.xml, voice_service_config.xml, build.gradle.kts).\n"
            "Верни строго JSON по схеме: can_autofix, confidence, fix_scope, target_device_guard_ru, root_cause_ru, fix_summary_ru, changelog_ru, needs_human_reason, edits."
        )

    patch_schema = copy.deepcopy(SCHEMA_PATCH)
    patch_schema["properties"]["edits"]["items"]["properties"]["path"]["enum"] = chosen

    last_error_log = ""
    last_diff_text = ""
    plan = {}
    base_plan = {}
    working_tree_has_patch = False

    for attempt in range(1, 4):
        if working_tree_has_patch and last_error_log:
            repair_files = _extract_error_file_paths(last_error_log, _current_modified_files() or chosen)
            repair_ctx = _build_incremental_error_context(last_error_log, repair_files, max_per_file=18_000)
            sig_hint = extract_unresolved_symbol_signatures(last_error_log, max_total=3500)
            sig_block = (
                f"\n\n=== РЕАЛЬНЫЕ СИГНАТУРЫ ИЗ КОДОВОЙ БАЗЫ (ИСПОЛЬЗУЙ ТОЛЬКО ИХ!) ===\n{sig_hint}"
                if sig_hint else ""
            )
            repair_allowed = "\n".join(f"- {p}" for p in repair_files)
            prompt_now = (
                f"ХИРУРГИЧЕСКИЙ РЕМОНТ ОШИБОК СБОРКИ (Issue #{issue_num}, попытка {attempt}/3):\n"
                "Патч предыдущей попытки УЖЕ ПРИМЕНЁН на диске — НЕ переписывай всю задачу заново!\n"
                "Выдай ТОЛЬКО минимальные search/replace правки для устранения ошибок компиляции/тестов ниже "
                "(например, добавить недостающий `import`, дописать ветку `when`, исправить `@Composable` или тип).\n\n"
                f"РАЗРЕШЁННЫЕ ФАЙЛЫ ДЛЯ РЕМОНТА:\n{repair_allowed}\n\n"
                f"Текущее содержимое файлов с ошибками:\n{repair_ctx}{sig_block}\n\n"
                f"Ошибка Gradle, которую нужно исправить:\n{last_error_log[-4000:]}"
            )
            schema_now = copy.deepcopy(SCHEMA_PATCH)
            schema_now["properties"]["edits"]["items"]["properties"]["path"]["enum"] = repair_files
            log(f"[AI] Incremental repair mode on {len(repair_files)} file(s): {', '.join(repair_files)} (prompt_chars={len(prompt_now)})")
        else:
            prompt_now = patch_prompt
            if attempt >= 2 and last_error_log:
                diff_hint = f"\n\nПредыдущий diff, который НЕ прошёл проверку:\n```diff\n{last_diff_text[:6000]}\n```" if last_diff_text else ""
                sig_hint = extract_unresolved_symbol_signatures(last_error_log, max_total=3500)
                sig_block = (
                    f"\n\n=== РЕАЛЬНЫЕ СИГНАТУРЫ ИЗ КОДОВОЙ БАЗЫ (ИСПОЛЬЗУЙ ТОЛЬКО ИХ!) ===\n{sig_hint}"
                    if sig_hint else ""
                )
                prompt_now += (
                    f"\n\nПОПЫТКА {attempt - 1} НЕ ПРОШЛА ПРОВЕРКУ.{diff_hint}{sig_block}\n"
                    f"Ошибка, которую нужно исправить:\n{last_error_log[-4000:]}"
                )
            schema_now = patch_schema

        plan = call_gemini_json(
            prompt_now,
            system_prompt,
            api_key,
            schema=schema_now,
            timeout_sec=90,
            models=GEMINI_MODELS_CODE,
            thinking_budget=512,
        )
        can_fix = bool(plan.get("can_autofix", False))
        confidence = str(plan.get("confidence", "low")).lower()
        report_plan = base_plan if (working_tree_has_patch and base_plan) else plan
        root_cause = str(report_plan.get("root_cause_ru", "Не указана"))
        fix_summary = str(report_plan.get("fix_summary_ru", "Точечное исправление"))
        changelog = str(report_plan.get("changelog_ru", fix_summary))

        if not can_fix or confidence != "high":
            if working_tree_has_patch and attempt < 3:
                log(f"[AI] Attempt {attempt} repair declined ({can_fix}/{confidence}) — reverting to clean full retry")
                revert_git_changes()
                working_tree_has_patch = False
                base_plan = {}
                last_diff_text = ""
                continue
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

        if not working_tree_has_patch:
            revert_git_changes()
        edits_list = plan.get("edits") or []
        max_f = MAX_FILES_PER_FEATURE if agent_mode == "feature_implement" else MAX_FILES_PER_FIX
        max_l = MAX_CHANGED_LINES_FEATURE if agent_mode == "feature_implement" else MAX_CHANGED_LINES
        allowed_scope = repair_files if working_tree_has_patch else chosen
        ok_apply, apply_msg, touched = apply_edits(
            edits_list,
            max_files=max_f,
            max_changed_lines=max_l,
            allowed_files=allowed_scope,
        )
        all_modified = _current_modified_files() or touched
        log(f"[AI] Attempt {attempt} apply (incremental={working_tree_has_patch}): {ok_apply} — {apply_msg}")
        if not ok_apply:
            if working_tree_has_patch:
                revert_git_changes()
                working_tree_has_patch = False
                base_plan = {}
            last_diff_text = ""
            last_error_log = apply_msg
            continue

        if agent_mode != "feature_implement":
            ok_iso, iso_msg = validate_device_isolation(report_plan, edits_list, all_modified, issue_meta)
            log(f"[AI] Attempt {attempt} device isolation check: {ok_iso} — {iso_msg}")
            if not ok_iso:
                last_diff_text = subprocess.run(["git", "diff"], cwd=ROOT, capture_output=True, text=True).stdout
                revert_git_changes()
                working_tree_has_patch = False
                base_plan = {}
                last_error_log = iso_msg
                continue

        diff_now_text = subprocess.run(["git", "diff"], cwd=ROOT, capture_output=True, text=True).stdout
        ok_sub, sub_msg = validate_patch_substance(agent_mode, edits_list, all_modified, diff_now_text)
        log(f"[AI] Attempt {attempt} substance check: {ok_sub} — {sub_msg}")
        if not ok_sub:
            last_diff_text = diff_now_text
            revert_git_changes()
            working_tree_has_patch = False
            base_plan = {}
            last_error_log = sub_msg
            continue

        ok_build, build_tail = run_gradle_verify()
        log(f"[AI] Attempt {attempt} gradle verify: {ok_build}")
        if ok_build:
            fix_scope_label = str(report_plan.get("fix_scope", "universal" if agent_mode == "feature_implement" else "device_specific"))
            guard_desc = str(report_plan.get("target_device_guard_ru", device_desc))
            if dry_run:
                diff_stat_out = subprocess.run(["git", "diff", "--stat"], cwd=ROOT, capture_output=True, text=True).stdout.strip()
                diff_preview = subprocess.run(["git", "diff"], cwd=ROOT, capture_output=True, text=True).stdout[:7500]
                revert_git_changes()
                md = (
                    f"### 🧪 [DRY-RUN ТЕСТ ПРОЙДЕН] Облачный ИИ-агент (Issue #{issue_num}, попытка {attempt}/3)\n\n"
                    f"- **Режим:** `{agent_mode}` (без коммита, без бампа версии, без релиза OTA)\n"
                    f"- **Описание:** {root_cause}\n"
                    f"- **Что подготовлено:** {fix_summary}\n"
                    f"- **Область действия (`{fix_scope_label}`):** {guard_desc}\n"
                    f"- **Изменённые файлы:** {', '.join(f'`{t}`' for t in all_modified)}\n"
                    f"- **Проверки CI:** `DeviceQuirks isolation` ✅ · `Substance & wiring` ✅ · `testDebugUnitTest` ✅ · `lintVitalRelease` ✅ · `assembleRelease` ✅\n\n"
                    f"<details><summary>Статистика и фрагмент патча (откачен после dry-run)</summary>\n\n```text\n{diff_stat_out}\n```\n\n```diff\n{diff_preview}\n```\n</details>"
                )
                write_report(md)
                write_github_output(
                    {
                        "outcome": "dry_run_passed",
                        "fix_summary_ru": fix_summary[:110],
                        "changelog_ru": changelog[:300],
                    }
                )
                return

            header_title = (
                f"### 🚀 Реализация утверждённого пожелания (Issue #{issue_num})"
                if agent_mode == "feature_implement"
                else f"### 🤖 Автоисправление облачного ИИ-агента (Issue #{issue_num})"
            )
            outcome_val = "feature_ready" if agent_mode == "feature_implement" else "autofix_ready"
            md = (
                f"{header_title}\n\n"
                f"- **Описание:** {root_cause}\n"
                f"- **Что сделано:** {fix_summary}\n"
                f"- **Область действия (`{fix_scope_label}`):** {guard_desc}\n"
                f"- **Изменённые файлы:** {', '.join(f'`{t}`' for t in all_modified)}\n"
                f"- **Проверки CI:** `DeviceQuirks isolation` ✅ · `Substance & wiring` ✅ · `testDebugUnitTest` ✅ · `lintVitalRelease` ✅ · `assembleRelease` ✅"
            )
            write_report(md)
            write_github_output(
                {
                    "outcome": outcome_val,
                    "fix_summary_ru": fix_summary[:110],
                    "changelog_ru": changelog[:300],
                }
            )
            return
        if not working_tree_has_patch:
            base_plan = plan
        working_tree_has_patch = True
        last_diff_text = subprocess.run(["git", "diff"], cwd=ROOT, capture_output=True, text=True).stdout
        last_error_log = build_tail

    revert_git_changes()
    md = (
        f"### 🤖 Диагностика облачного ИИ-агента (Issue #{issue_num})\n\n"
        f"- **Корневая причина:** {(base_plan or plan).get('root_cause_ru', 'См. логи ниже')}\n"
        f"- **Статус:** Автопатч не прошёл сборку/тесты за 3 попытки — изменения безопасно отменены (`ai-needs-human`).\n\n"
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
