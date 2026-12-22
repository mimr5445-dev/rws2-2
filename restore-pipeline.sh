#!/usr/bin/env bash
# ---------------------------------------------------------------------------
# restore-pipeline.sh — يستعيد بنية التحديث والنشر إن حُذفت.
#
#   ./restore-pipeline.sh --check     فحص فقط: ما الموجود وما المفقود (لا يعدّل شيئاً)
#   ./restore-pipeline.sh             استعادة تلقائية من آخر إصدار منشور (vX.Y.Z)
#   ./restore-pipeline.sh v1.0.1      استعادة من وسم محدد
#   ./restore-pipeline.sh <commit>    استعادة من التزام محدد
#
# سبب الحاجة: بعض أدوات التصدير (Google AI Studio / Android Studio) ترفع شجرة
# مشروع كاملة، فتحذف ما ليس في نسختها المحلية — ومنه .github/scripts/نظام التحديث.
# ---------------------------------------------------------------------------
set -uo pipefail

cd "$(dirname "$0")" || exit 1

RED=$'\033[31m'; GREEN=$'\033[32m'; YELLOW=$'\033[33m'; BOLD=$'\033[1m'; OFF=$'\033[0m'
if [ ! -t 1 ]; then RED=""; GREEN=""; YELLOW=""; BOLD=""; OFF=""; fi

# الملفات/المجلدات التي يجب أن تبقى موجودة
CRITICAL_PATHS=(
  ".github/workflows/release.yml"
  ".github/workflows/branch-build.yml"
  "scripts/ci/version.py"
  "scripts/ci/make_manifest.py"
  "scripts/ci/make_patch.py"
  "release-notes.json"
  "AGENTS.md"
  "GEMINI.md"
  "restore-pipeline.sh"
  "app/src/main/java/com/aistudio/rakanstudio/update/UpdateModels.kt"
  "app/src/main/java/com/aistudio/rakanstudio/update/UpdateRepository.kt"
  "app/src/main/java/com/aistudio/rakanstudio/update/ApkUpdateManager.kt"
  "app/src/main/java/com/aistudio/rakanstudio/update/AppSigningInfo.kt"
  "app/src/main/java/com/aistudio/rakanstudio/update/PatchApplier.kt"
  "app/src/main/java/com/aistudio/rakanstudio/ui/screens/SettingsScreen.kt"
  "app/src/main/java/com/aistudio/rakanstudio/ui/viewmodel/UpdateViewModel.kt"
  "app/src/main/res/xml/file_paths.xml"
)

# ملفات تطبيق يعدّلها المستخدم عادةً: تُستعاد فقط إذا كان الملف غائباً كلياً
# (حتى لا نطمس تعديلات أحدث من الإصدار المنشور).
OPTIONAL_PATHS=(
  "app/src/main/java/com/aistudio/rakanstudio/MainActivity.kt"
  "app/src/main/java/com/aistudio/rakanstudio/ui/screens/HubScreen.kt"
  "app/src/main/AndroidManifest.xml"
  "app/build.gradle.kts"
  ".github/workflows/release.yml"
  ".github/workflows/branch-build.yml"
)

missing_paths=()
for path in "${CRITICAL_PATHS[@]}"; do
  if [ -e "$path" ]; then
    printf '%s  OK      %s%s\n' "$GREEN" "$OFF" "$path"
  else
    printf '%s  MISSING %s%s\n' "$RED" "$OFF" "$path"
    missing_paths+=("$path")
  fi
done

# وصلات التكامل داخل ملفات قد تكون موجودة لكن ناقصة التعديل
check_hook() {
  local file="$1" pattern="$2" label="$3"
  if [ ! -f "$file" ]; then
    printf '%s  MISSING %s%s  (%s — الملف نفسه غير موجود)\n' "$RED" "$OFF" "$label" "$file"
    return 1
  fi
  if grep -qF -- "$pattern" "$file"; then
    printf '%s  OK      %s%s\n' "$GREEN" "$OFF" "$label"
    return 0
  fi
  printf '%s  MISSING %s%s  (%s: أضف «%s»)\n' "$RED" "$OFF" "$label" "$file" "$pattern"
  return 1
}

MAIN_ACTIVITY="app/src/main/java/com/aistudio/rakanstudio/MainActivity.kt"
HUB_SCREEN="app/src/main/java/com/aistudio/rakanstudio/ui/screens/HubScreen.kt"
MANIFEST="app/src/main/AndroidManifest.xml"
GRADLE="app/build.gradle.kts"

hooks_ok=0
check_hook "$MAIN_ACTIVITY" "SettingsRoute" "MainActivity: مسار شاشة الإعدادات" || hooks_ok=1
check_hook "$MAIN_ACTIVITY" "UpdateViewModel" "MainActivity: ربط UpdateViewModel" || hooks_ok=1
check_hook "$HUB_SCREEN" "onOpenSettings" "HubScreen: زر الإعدادات" || hooks_ok=1
check_hook "$HUB_SCREEN" "hub_settings_pill" "HubScreen: عنصر واجهة الإعدادات" || hooks_ok=1
check_hook "$MANIFEST" "REQUEST_INSTALL_PACKAGES" "AndroidManifest: إذن تثبيت الحزم" || hooks_ok=1
check_hook "$MANIFEST" "updates" "AndroidManifest: FileProvider" || hooks_ok=1
check_hook "$MANIFEST" "INTERNET" "AndroidManifest: إذن الإنترنت" || hooks_ok=1
check_hook "$GRADLE" "UPDATE_MANIFEST_URL" "build.gradle.kts: عنوان بيان التحديث" || hooks_ok=1
check_hook "$GRADLE" "releaseConfig" "build.gradle.kts: توقيع الإصدار" || hooks_ok=1

echo
if [ "${1:-}" = "--check" ]; then
  if [ ${#missing_paths[@]} -eq 0 ] && [ "$hooks_ok" -eq 0 ]; then
    printf '%sكل الملفات والوصلات موجودة ✅%s\n' "$GREEN$BOLD" "$OFF"
    exit 0
  fi
  printf '%sهناك نواقص — نفّذ ./restore-pipeline.sh للاستعادة التلقائية.%s\n' "$YELLOW$BOLD" "$OFF"
  exit 2
fi

# ------------------------------------------------------------------ استعادة
REF="${1:-}"
if [ -z "$REF" ]; then
  REF=$(git describe --tags --abbrev=0 --match 'v[0-9]*' 2>/dev/null || true)
fi
if [ -z "$REF" ] && command -v gh >/dev/null 2>&1; then
  REF=$(gh release view --json tagName --jq .tagName 2>/dev/null || true)
fi
if [ -z "$REF" ]; then
  printf '%sلم أجد وسماً للإصدارات. حدّد المرجع بنفسك: ./restore-pipeline.sh <commit-or-tag>%s\n' "$RED" "$OFF"
  exit 1
fi

printf '\n%sالاستعادة من: %s%s\n' "$BOLD" "$REF" "$OFF"
restored=0
still_missing=()
for path in "${CRITICAL_PATHS[@]}" "${OPTIONAL_PATHS[@]}"; do
  [ -e "$path" ] && continue
  if git cat-file -e "$REF:$path" 2>/dev/null; then
    if git checkout "$REF" -- "$path" 2>/dev/null; then
      printf '%s  RESTORED%s %s\n' "$GREEN" "$OFF" "$path"
      restored=$((restored + 1))
    else
      still_missing+=("$path")
    fi
  else
    still_missing+=("$path")
  fi
done

printf '\nتمت استعادة %d ملف/مجلد.\n' "$restored"
if [ ${#still_missing[@]} -gt 0 ]; then
  printf '%sلم توجد في %s:%s\n' "$YELLOW" "$REF" "$OFF"
  printf '  - %s\n' "${still_missing[@]}"
fi

cat <<'EOF'

الخطوات التالية (يدوية — وصلات صغيرة داخل ملفات قد تكون أحدث):
  1) MainActivity.kt   : SettingsRoute + composable<SettingsRoute> + updateViewModel
  2) HubScreen.kt      : الوسيطان onOpenSettings / updateAvailable + زر الإعدادات
  3) AndroidManifest   : أذونات INTERNET و REQUEST_INSTALL_PACKAGES + FileProvider(@xml/file_paths)
  4) app/build.gradle.kts : releaseConfig + buildConfigField("UPDATE_MANIFEST_URL", …) + appVersionCode/appVersionName
راجع AGENTS.md القسم 7 للتفاصيل الكاملة.
ثم تحقّق:  ./restore-pipeline.sh --check
EOF

if [ "$hooks_ok" -ne 0 ]; then
  printf '\n%sما زالت وصلات التكامل ناقصة (انظر أعلاه) — أعدها قبل الرفع.%s\n' "$YELLOW$BOLD" "$OFF"
  exit 2
fi
exit 0
