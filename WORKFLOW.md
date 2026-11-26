# Lega (v1.2)

Lega membantu pemilik HP Android 11 ke atas menemukan berkas dan aplikasi yang memakai ruang paling besar, memeriksa isinya sebelum menghapus, dan menjaga penyimpanan tetap terkelola secara luring.

- **Developer**: Kris Dwi Antara
- **Team**: Sanepo Media
- **ID Paket**: `id.lega.storage`
- **Versi**: `1.2` (`versionCode: 3`)

[APK Lega 1.2 untuk Android 11 ke atas](Lega-v1.2.apk) · [Coba simulasi di browser](app/src/main/assets/index.html)

## Fitur Utama v1.2

1. **Pratinjau Media & Dokumen Terpadu (`PreviewActivity`)**:
   - **Foto & Gambar Animasi**: JPG, PNG, WebP, GIF/WebP animasi, HEIC/HEIF, AVIF, DNG/RAW (dengan fallback `BitmapFactory`), cubit zoom, putar 90 derajat, reset tampilan, dan info resolusi/EXIF.
   - **Video & Audio**: `VideoView` dengan poster frame awal (`MediaMetadataRetriever`), putar otomatis, tombol `-10 dtk` / `Putar-Jeda` / `+10 dtk` / `Bisu-Suara`, bilah posisi waktu, serta kartu info audio (judul, artis, bitrate, sampul album bila tersedia).
   - **PDF**: Render halaman resolusi tinggi, zoom, putar 90 derajat, dan navigasi halaman.
   - **Installer APK**: Membaca ikon aplikasi, nama paket, versi installer, perbandingan dengan versi yang sudah terpasang di HP, daftar izin, serta penjelajah entri arsip APK.
   - **Dokumen & Teks**: Ekstraksi teks `DOCX`, `ODT`, `EPUB`, berkas teks/kode (`TXT`, `MD`, `CSV`, `JSON`, `XML`, `LOG`, `SRT`, `HTML`, dll.), serta pratinjau entri arsip `ZIP`/`JAR`.
   - **Tindakan Langsung di Pratinjau**: Tombol **Lindungi**, **Pilih hapus**, **Bagikan**, **Buka dengan aplikasi lain**, serta navigasi **Sebelumnya / Berikutnya** antarberkas tanpa keluar dari pratinjau.
2. **Analisis Penyimpanan & Pembersihan Cerdas**:
   - **Rincian Kategori** dan **Folder Paling Boros** langsung di Ringkasan (ketuk untuk menyaring daftar berkas).
   - **Filter & Urutkan Lengkap**: Urutkan menurut ukuran terbesar/terkecil, terbaru/terlama, atau nama A-Z; filter umur berkas (`> 30 hari` hingga `> 1 tahun`), filter ukuran minimum, dan filter folder.
   - **Duplikat SHA-256 + Pilih Otomatis**: Temukan berkas identik berdasarkan isi SHA-256, lalu pilih salinan ekstra secara otomatis sambil menyisakan versi terbaru atau terlama.
   - **File Sementara & Folder Kosong**: Deteksi kandidat `.tmp`, `.log`, `.bak`, `.crdownload`, `.part`, berkas 0 byte, serta inspeksi dan penghapusan folder yang benar-benar kosong.
   - **Aplikasi Terpasang**: Menampilkan ikon aplikasi asli, versi, ukuran paket/data/cache, pengurutan cache terbesar, dan filter aplikasi dengan cache `>= 50 MB`.
3. **Tema Terang & Gelap**:
   - Tombol ganti tema di bilah atas yang menyelaraskan WebView, layar pratinjau, status bar, dan navigation bar.
4. **Menu Tentang & Auto-Update via GitHub Desktop**:
   - Menampilkan versi aplikasi, informasi pengembang (**Kris Dwi Antara** / **Sanepo Media**), status izin perangkat, catatan rilis, serta pemeriksa pembaruan otomatis dari GitHub (`update.json` di branch atau GitHub Releases).

## Cara Rilis Auto-Update Menggunakan GitHub Desktop

1. Jika ingin menanamkan repositori default di dalam APK, isi `GITHUB_REPO` di [app/build.gradle](app/build.gradle) (contoh: `"krisdwiantara/Lega"`). Pengguna juga dapat mengaturnya langsung di aplikasi melalui **Tentang > Atur sumber GitHub**.
2. Bangun APK versi baru, lalu salin ke folder repositori ini (misalnya `Lega-v1.3.apk`).
3. Perbarui [update.json](update.json):
   - Naikkan `versionCode` (harus lebih tinggi dari versi sebelumnya, misal `4`)
   - Perbarui `versionName` (misal `"1.3"`)
   - Sesuaikan `apkFile` (misal `"Lega-v1.3.apk"`), `releasedAt`, `sha256` (opsional, disarankan), dan `changelog`.
4. Buka **GitHub Desktop**, periksa berkas `update.json` dan `.apk` baru, lalu lakukan **Commit** dan **Push origin**.
5. Buka aplikasi Lega di HP Android, masuk ke tab **Tentang**, lalu ketuk **Periksa pembaruan**. Lega akan mengunduh APK dari GitHub, memverifikasi ID paket & hash SHA-256, lalu membuka installer Android.

## Membangun dan Menguji

Proyek menggunakan Java 17, Android SDK 34, dan Gradle Wrapper:

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
```

Menjalankan uji logika indeks & duplikat (`qa/FileIndexCheck.java`):

```powershell
javac -d build\qa app\src\main\java\id\lega\storage\FileIndex.java app\src\main\java\id\lega\storage\DuplicateFinder.java qa\FileIndexCheck.java
java -cp build\qa id.lega.storage.FileIndexCheck
```
