# নিয়ন লিফ কিবোর্ড (অ্যান্ড্রয়েড)

## GitHub-এ APK বানানোর ধাপ
1. github.com-এ নতুন একটি **repository** খুলুন (নাম: NeonLeafKeyboard)।
2. এই ZIP খুলে ভেতরের **সব ফাইল ও ফোল্ডার** (`.github` ফোল্ডারসহ) repository-তে আপলোড করুন।
   - ওয়েবসাইটে: **Add file → Upload files** চাপুন, ফোল্ডারগুলো টেনে ফেলুন, তারপর **Commit changes**।
   - `.github` একটি লুকানো নামের ফোল্ডার। আপলোডের পর repository-তে `.github/workflows/build.yml` আছে কি না দেখে নিন।
3. repository-র **Actions** ট্যাবে যান। "Build APK" নামে একটা কাজ নিজে নিজে চলবে (না চললে বাঁ পাশে **Build APK → Run workflow** চাপুন)।
4. সবুজ টিক চিহ্ন এলে ওই রানে ঢুকে নিচে **Artifacts** থেকে `NeonLeaf-Keyboard-APK` ডাউনলোড করুন। ZIP খুললে `.apk` ফাইল পাবেন।
5. APK ফোনে ইনস্টল করুন, অ্যাপ খুলুন। অ্যাপ নিজেই বাংলা ভয়েসে দুই ধাপ দেখাবে: কিবোর্ড চালু করা, তারপর বেছে নেওয়া।

## বিল্ড ব্যর্থ হলে
লাল ❌ চিহ্ন এলে ওই রানে ঢুকে ব্যর্থ ধাপে ক্লিক করুন। লাল লেখাগুলো কপি করে আমাকে পাঠান, আমি ঠিক করে দেব।

## কোথায় কী আছে
- `app/src/main/assets/web/` — কিবোর্ডের চেহারা (HTML/CSS/JS, টেস্ট ১১১-এর ডিজাইন)।
- `app/src/main/java/com/neonleaf/keyboard/NeonLeafIME.kt` — আসল কিবোর্ড সার্ভিস।
- `app/src/main/java/com/neonleaf/keyboard/MainActivity.kt` — সেটআপ ও অডিও গাইড।
