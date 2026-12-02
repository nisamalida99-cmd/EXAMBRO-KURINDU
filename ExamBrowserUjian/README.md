# ExamBrowser Ujian (Android)

Proyek aplikasi ExamBrowser berbasis Android (Kotlin) siap compile menggunakan Android Studio maupun GitHub Actions.

## Cara Build APK Tanpa Android Studio (Via GitHub Actions)
1. Buat repositori baru di GitHub.
2. Ekstrak file `ExamBrowserUjian.zip` ini, lalu unggah seluruh isinya (termasuk folder `.github`) ke repositori GitHub Anda.
3. Buka tab **Actions** pada repositori GitHub dan tunggu proses **Build ExamBrowser APK** selesai (sekitar 2-3 menit).
4. Unduh file `app-debug.apk` pada bagian **Artifacts** di halaman workflow yang telah selesai.

## Format QR Code untuk Pengawas
- **QR Mulai Ujian (URL + Token Keluar):** `https://link-ujian-anda.com|TOKEN2026`
- **QR Keluar Ujian:** `TOKEN2026`
