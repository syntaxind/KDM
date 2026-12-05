# Katalis Download Manager (KDM)

[English](README.en.md)

Pengelola unduhan open source untuk Android. Tanpa akun dan tanpa iklan.

> Masih tahap pengembangan awal.

## Fitur

- Unduhan HTTP/HTTPS dengan jeda, lanjut, dan coba ulang otomatis
- Hingga 8 koneksi per file jika server mendukung (bawaan 4)
- Tonton video selagi masih diunduh
- Tab Semua, Aktif, Selesai, Gagal, serta kategori otomatis
- Browser bawaan yang menangkap tautan unduhan dan video langsung (MP4, WebM, MKV, dan sejenisnya)
- Terima tautan lewat menu Bagikan, skema `katalisdm://`, atau Firefox Android
- Bahasa Indonesia dan Inggris, mode terang dan gelap

## Belum tersedia

Torrent/magnet, streaming HLS/DASH, ekstensi browser desktop, penerusan cookie login, dan iOS. Konten ber-DRM tidak didukung. Unduhan YouTube dari browser bawaan diblokir.

## Privasi

KDM tidak menyertakan iklan atau pustaka analitik. Browser bawaan memakai Google sebagai halaman awal dan pencarian, dan situs yang Anda buka memiliki kebijakan privasinya sendiri.

## Pasang

Android 7.0 (API 24) atau lebih baru. APK debug tersedia di tab **Actions**: buka build `main` terbaru, lalu unduh `kdm-debug-apk` (perlu masuk akun GitHub).

## Build sendiri

Perlu JDK 21 dan Android SDK.

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest
```

Hasil APK ada di `app/build/outputs/apk/debug/`.

## Berkontribusi

Laporkan masalah lewat Issues atau kirim pull request. Sertakan versi Android dan langkah untuk mengulang masalah.

Gunakan KDM hanya untuk konten yang boleh Anda unduh.

## Lisensi

[GNU GPL v3.0](LICENSE). Font Plus Jakarta Sans dan Space Grotesk memakai SIL Open Font License 1.1, lihat folder [licenses](licenses).
