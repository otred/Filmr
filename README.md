# Filmr TV (Android & Android TV)

تطبيق بث متكامل بواجهة داكنة مستوحاة من **Nuvio TV** يدعم:
1. **إضافات Stremio** (`manifest.json` / `stremio://`) لجلب الكتالوجات والروابط والترجمات.
2. **إضافات ومستودعات CloudStream / JS** مع ميزة المسح عبر **QR Code** من الجوال لإضافة المستودعات مباشرة للتلفاز.
3. **تشغيل التورنت المباشر P2P** (`magnet:` و `infoHash`) وبثه داخل المشغل دون انتظار اكتمال التحميل.
4. **مشغل Media3 ExoPlayer** مع مطابقة تردد الشاشة التلقائية (Auto Frame Rate) ودعم إرسال الروابط والترجمات للمشغلات الخارجية (VLC, MX Player, Just Player, Vimu).

## طريقة البناء والحصول على ملف APK عبر GitHub Actions (من الجوال)

1. فك الضغط عن الملف في مجلد المشروع داخل Termux:
   ```bash
   unzip FilmrTV-Project.zip -d FilmrTV
   cd FilmrTV
   ```
2. ارفع الملفات إلى مستودعك على GitHub:
   ```bash
   git init
   git add .
   git commit -m "Initial Filmr TV project"
   git branch -M main
   git remote add origin https://github.com/USERNAME/REPO.git
   git push -u origin main
   ```
3. افتح تبويب **Actions** في مستودعك على GitHub، وسيقوم ملف `.github/workflows/android-build.yml` ببناء ملف `FilmrTV-debug-apk` تلقائياً لتتمكن من تحميله وتثبيته مباشرة.
