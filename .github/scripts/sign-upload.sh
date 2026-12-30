#!/usr/bin/env bash
# يوقّع حزمة Google Play بمفتاح الرفع من أسرار المستودع، ولا يطبع أي سر ولا يحفظه.
#   sign-upload.sh check                 يتأكد من السرّين قبل البناء
#   sign-upload.sh sign <in.aab> <out>   يوقّع الحزمة ويتحقق منها
# السرّان: MUKABBIRA_KS_B64 (ملف المفتاح بترميز base64) وMUKABBIRA_KS_PASSWORD (كلمة سره)
set -euo pipefail
set +x
umask 077

ALIAS="mukabbira-upload"

fail() { echo "::error title=توقيع الرفع::$1"; exit 1; }

[ -n "${MUKABBIRA_KS_B64:-}" ] || fail "السر MUKABBIRA_KS_B64 غير موجود في أسرار المستودع"
[ -n "${MUKABBIRA_KS_PASSWORD:-}" ] || fail "السر MUKABBIRA_KS_PASSWORD غير موجود في أسرار المستودع"

# أخطاء اللصق الشائعة، بلا طباعة شيء من القيمة ولا طولها
case "$MUKABBIRA_KS_B64" in
  *pbcopy*|*Downloads*) fail "في السر MUKABBIRA_KS_B64 نص الأمر نفسه، لا نص المفتاح الذي ينتجه الأمر" ;;
  *drive.google.com*|*http*://*) fail "في السر MUKABBIRA_KS_B64 رابط، لا نص المفتاح" ;;
  *"BEGIN CERTIFICATE"*) fail "في السر MUKABBIRA_KS_B64 الشهادة، لا ملف المفتاح" ;;
esac
[ "$(printf '%s' "$MUKABBIRA_KS_B64" | tr -d '[:space:]')" != "$(printf '%s' "$MUKABBIRA_KS_PASSWORD" | tr -d '[:space:]')" ] \
  || fail "في السر MUKABBIRA_KS_B64 كلمة السر نفسها، لا نص المفتاح"
[ "${#MUKABBIRA_KS_B64}" -ge 1000 ] || fail "النص في السر MUKABBIRA_KS_B64 أقصر من أن يكون ملف مفتاح"

# النسخ واللصق قد يضيف سطرًا أو فراغًا في الطرفين
KS_PASS="$(printf '%s' "$MUKABBIRA_KS_PASSWORD" | tr -d '\r\n' | sed 's/^[[:space:]]*//; s/[[:space:]]*$//')"
[ -n "$KS_PASS" ] || fail "السر MUKABBIRA_KS_PASSWORD فارغ"
if [ -n "${GITHUB_ACTIONS:-}" ]; then echo "::add-mask::$KS_PASS"; fi
export KS_PASS

WORK="$(mktemp -d "${RUNNER_TEMP:-/tmp}/sign.XXXXXX")"
trap 'rm -rf -- "$WORK"' EXIT
KS="$WORK/upload.jks"

printf '%s' "$MUKABBIRA_KS_B64" | tr -d '[:space:]' | sed 's/^data:[^,]*,//' | base64 -d > "$KS" 2>/dev/null \
  || fail "السر MUKABBIRA_KS_B64 ليس نص base64 سليمًا"
unset MUKABBIRA_KS_B64 MUKABBIRA_KS_PASSWORD

keytool -list -keystore "$KS" -storepass:env KS_PASS > "$WORK/list.txt" 2>&1 \
  || fail "لم يُفتح ملف المفتاح: كلمة السر MUKABBIRA_KS_PASSWORD خاطئة، أو الملف في MUKABBIRA_KS_B64 ناقص"
keytool -exportcert -rfc -keystore "$KS" -storepass:env KS_PASS -alias "$ALIAS" > "$WORK/cert.pem" 2>/dev/null \
  || fail "ملف المفتاح لا يحوي الاسم $ALIAS، فهو ليس مفتاح رفع المكبّرة"

# البصمة عامة، وتُطابَق مع شهادة الرفع الظاهرة في Play Console
print_cert() { keytool -printcert -file "$WORK/cert.pem" | grep -E 'SHA1:|SHA256:'; }

case "${1:-}" in
  check)
    echo "السرّان سليمان، وبصمة شهادة الرفع:"
    print_cert
    ;;
  sign)
    IN="${2:?}"; OUT="${3:?}"
    cp "$IN" "$WORK/app.aab"
    # يُزال توقيع التثبيت اليدوي، وخريطة R8 (23 ميغابايت) لأن حد الرفع من المتصفح لا يتسع لها
    zip -q -d "$WORK/app.aab" 'META-INF/*' 'BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map' \
      || fail "تعذّر تجهيز الحزمة للتوقيع"
    jarsigner -keystore "$KS" -storepass:env KS_PASS -keypass:env KS_PASS \
      -sigalg SHA256withRSA -digestalg SHA-256 "$WORK/app.aab" "$ALIAS" > "$WORK/sign.txt" 2>&1 \
      || fail "فشل توقيع الحزمة بمفتاح الرفع"
    # الموقّع فعلًا هو مفتاح الرفع نفسه، والتوقيع سليم
    jarsigner -verify "$WORK/app.aab" > "$WORK/verify.txt" 2>&1 || fail "التوقيع غير سليم"
    grep -q '^jar verified' "$WORK/verify.txt" || fail "التوقيع غير سليم"
    want="$(keytool -printcert -file "$WORK/cert.pem" | sed -n 's/.*SHA256: *//p')"
    got="$(keytool -printcert -jarfile "$WORK/app.aab" | sed -n 's/.*SHA256: *//p')"
    [ -n "$want" ] && [ "$want" = "$got" ] || fail "شهادة الحزمة لا تطابق مفتاح الرفع"
    mkdir -p "$(dirname "$OUT")"
    cp "$WORK/app.aab" "$OUT"
    chmod 644 "$OUT"
    echo "وُقّعت الحزمة بمفتاح الرفع، وبصمة شهادتها:"
    print_cert
    stat -c '%n: %s bytes' "$OUT"
    ;;
  *) fail "أمر غير معروف" ;;
esac
