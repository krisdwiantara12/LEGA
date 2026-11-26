# Lega (v1.4)

Lega membantu pemilik HP Android 11 ke atas memeriksa penyimpanan bersama, mempratinjau isi media dengan jelas sebelum bertindak, dan membersihkan ruang tanpa risiko asal hapus.

- **Developer**: Kris Dwi Antara
- **Team**: Sanepo Media
- **ID Paket**: `id.lega.storage`
- **Versi**: `1.4` (`versionCode: 5`)
- **Repositori**: `krisdwiantara12/LEGA`

[APK Lega 1.4 untuk Android 11 ke atas](Lega-v1.4.apk) · [Coba simulasi di browser](app/src/main/assets/index.html)

## Fitur Utama v1.4

1. **Tampilan Standar Internasional Berbasis Ikon & Grid Galeri**:
   - Baris kontrol **Pratinjau Media3 ExoPlayer** dan foto disederhanakan memakai ikon vektor standar, mode layar penuh (ketuk layar media), menu opsi ringkas (`...`), serta gestur geser kiri/kanan.
   - Tab Berkas mendukung pengalih tampilan **Daftar / Grid Galeri (2-3 kolom)** serta grid **Pintas Cepat** 2 kolom di Ringkasan.
2. **Anti Asal Hapus (Jelas Nama, Lokasi, Ukuran & Alasan)**:
   - **Rekomendasi Pembersihan Aman** & filter **APK Sudah Terpasang** selalu membuka daftar tinjauan eksplisit lengkap dengan alasan, tombol pratinjau, dan centang per berkas.
   - Konfirmasi hapus/karantina di modal WebView maupun pratinjau native selalu mencantumkan nama berkas, ukuran, dan folder lengkap, termasuk konfirmasi saat menghapus permanen satu item di Karantina.
   - Tersedia pratinjau berkas dari dalam **Karantina lokal**, tombol **Urungkan barusan**, dan pemulihan langsung kembali ke daftar berkas.
3. **Otomatisasi Pembaruan Langsung di Aplikasi & Preferensi**:
   - `UpdateManager` memverifikasi SHA-256 berkas maupun sertifikat penandatanganan APK (`krisdwiantara12/LEGA`) sebelum meluncurkan pemasang Android agar pembaruan via tombol **Periksa pembaruan** langsung berjalan aman di perangkat.
   - Dukungan opsi tema **Otomatis (sistem) / Terang / Gelap**, Bahasa **Indonesia / English** lengkap hingga catatan rilis, format angka sesuai bahasa aktif, serta total cache terukur di tab Aplikasi.

## Kunci Tanda Tangan APK (Penting)

- Proyek memakai `keystore/lega-signing.keystore` melalui `keystore.properties` (di-ignore oleh Git dan **tidak** boleh di-upload ke repositori publik).
- Selalu cadangkan `keystore/lega-signing.keystore` dan `keystore.properties` di luar repositori agar pembaruan lewat tombol Update di aplikasi terus cocok tanda tangannya.

## Cara Rilis Auto-Update Menggunakan GitHub Desktop

Jalankan perintah berikut dari folder `Lega`:

```powershell
.\prepare-release.ps1 -VersionName 1.4 -Changelog @("Catatan perubahan 1", "Catatan perubahan 2")
```

Skrip ini menaikkan `versionCode` & `versionName` di [app/build.gradle](app/build.gradle), membangun & menjalankan Android Lint, memverifikasi sertifikat `apksigner` agar cocok dengan `expectedCertSha256`, menyalin APK baru ke `Lega-v1.4.apk`, serta menulis SHA-256 terbaru ke [update.json](update.json). Setelah itu cukup buka **GitHub Desktop**, commit berkas baru, lalu klik **Push origin**. Di HP Android, pengguna tinggal menekan **Tentang > Periksa pembaruan > Unduh & pasang APK** tanpa memindahkan berkas APK manual ke perangkat.

## Membangun dan Menguji

```powershell
.\gradlew.bat :app:assembleDebug :app:lintDebug
javac -d build\qa app\src\main\java\id\lega\storage\FileIndex.java app\src\main\java\id\lega\storage\DuplicateFinder.java qa\FileIndexCheck.java
java -cp build\qa id.lega.storage.FileIndexCheck
```
