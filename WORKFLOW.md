# Lega (v1.3)

Lega membantu pemilik HP Android 11 ke atas menemukan berkas dan aplikasi yang memakai ruang paling besar, memeriksa isinya sebelum menghapus, dan menjaga penyimpanan tetap terkelola secara luring.

- **Developer**: Kris Dwi Antara
- **Team**: Sanepo Media
- **ID Paket**: `id.lega.storage`
- **Versi**: `1.3` (`versionCode: 4`)
- **Repositori**: `krisdwiantara12/LEGA`

[APK Lega 1.3 untuk Android 11 ke atas](Lega-v1.3.apk) · [Coba simulasi di browser](app/src/main/assets/index.html)

## Fitur Utama v1.3

1. **Karantina Lokal 7 Hari & Pembaruan Indeks Inkremental**:
   - Berkas yang dipilih dapat dipindahkan ke `.LegaKarantina` (instan di penyimpanan yang sama) dengan masa simpan 7 hari sebelum dibersihkan otomatis, dilengkapi menu **Karantina lokal** untuk **Pulihkan**, **Pulihkan semua**, atau **Kosongkan permanen**.
   - Penghapusan dan karantina langsung memperbarui indeks memori, daftar duplikat (`DuplicateFinder.pruned`), dan kapasitas `StatFs` tanpa memaksa pemindaian ulang penuh.
2. **Pintas Pembersihan, Proporsi Penyimpanan, & Seleksi Cepat**:
   - **Proporsi Ruang Terpakai** menggabungkan berkas terpindai, aplikasi terukur, sistem/area privat, dan ruang bebas.
   - **Pintas Cepat Pembersihan** otomatis mendeteksi folder **WhatsApp Terkirim (Sent)**, **Media WhatsApp**, **Telegram**, **Screenshot**, dan **Rekaman Layar**.
   - Tombol **Pilih yang tampil (maks. 100)** di tab Berkas serta **Salin lokasi** di modal detail maupun layar pratinjau.
3. **Pratinjau Media Terpadu dengan Media3 ExoPlayer (`PreviewActivity`)**:
   - Pemutaran video dan audio memakai **AndroidX Media3 ExoPlayer** (`SurfaceView` proporsional + poster frame awal `MediaMetadataRetriever`), mendukung kontrol `-10 dtk`, `Putar/Jeda`, `+10 dtk`, `Bisu/Suara`, dan fallback ke aplikasi lain bila codec tidak tersedia.
   - Mendukung foto (EXIF, zoom, putar 90 derajat), PDF (halaman, zoom, putar), info paket APK (ikon, versi terpasang, izin, arsip), dokumen `DOCX`/`ODT`/`EPUB`, teks/kode UTF-8, dan arsip `ZIP`/`JAR`, lengkap dengan tombol **Lindungi**, **Pilih hapus**, **Bagikan**, **Salin jalur**, dan **Sebelumnya / Berikutnya**.
4. **Otomatisasi, Pengingat, & Dwibahasa (ID / EN)**:
   - Pengecekan update otomatis tiap 24 jam di latar + banner pembaruan di Ringkasan (`krisdwiantara12/LEGA`).
   - Pengingat opsional ruang hampir penuh (`< 10%` atau `< 2 GB`) via `LowSpaceJob`.
   - Dukungan penuh bahasa **Indonesia** dan **English** (otomatis atau manual) beserta **Tema Terang & Gelap**.

## Kunci Tanda Tangan APK (Penting)

- Proyek memakai `keystore/lega-signing.keystore` melalui `keystore.properties` (di-ignore oleh Git dan **tidak** boleh di-upload ke repositori publik).
- Selalu cadangkan `keystore/lega-signing.keystore` dan `keystore.properties` di tempat aman agar pembaruan versi berikutnya lewat GitHub tetap bisa menimpa versi sebelumnya tanpa konflik tanda tangan.

## Cara Rilis Auto-Update Menggunakan GitHub Desktop

Jalankan satu perintah berikut dari folder `Lega`:

```powershell
.\prepare-release.ps1 -VersionName 1.4 -Changelog "Catatan perubahan versi 1.4"
```

Skrip ini menaikkan `versionCode` & `versionName` di [app/build.gradle](app/build.gradle), membangun & menjalankan Android Lint, memverifikasi sertifikat `apksigner` agar cocok dengan `expectedCertSha256`, menyalin APK baru ke `Lega-v1.4.apk`, serta menulis SHA-256 terbaru ke [update.json](update.json). Setelah itu cukup buka **GitHub Desktop**, commit berkas baru, lalu klik **Push origin**.

## Membangun dan Menguji

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
javac -d build\qa app\src\main\java\id\lega\storage\FileIndex.java app\src\main\java\id\lega\storage\DuplicateFinder.java qa\FileIndexCheck.java
java -cp build\qa id.lega.storage.FileIndexCheck
```
