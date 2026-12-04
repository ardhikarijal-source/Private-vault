# Dhika App

Aplikasi Android brankas pribadi dengan PIN dan biometrik untuk menyimpan foto, video, dan CBZ terenkripsi.

## Unduh Dhika App

Unduh APK bertanda tangan dari [GitHub Releases resmi](https://github.com/ardhikarijal-source/Private-vault/releases/latest). Aplikasi dapat memberi tahu saat ada versi baru dan membuka halaman rilis. Ikuti hasil pemeriksaan Play Protect saat memasang APK. Bila Google menandai APK rilis dan pengembang menduga hasilnya keliru, gunakan [jalur banding Play Protect](https://support.google.com/googleplay/answer/2812853).

Perbarui pemasangan yang sudah ada dengan APK rilis bertanda tangan sama. Jika Android menolak pembaruan karena sertifikat berbeda, buat dan verifikasi backup brankas sebelum mempertimbangkan pemasangan ulang. Menghapus aplikasi atau data aplikasi menghapus brankas lokal.

## Build dan verifikasi APK

- Buka **Actions → Build APK** untuk melihat hasil build debug dan lint. Artefak **DhikaApp-debug-apk** digunakan untuk pengujian.
- Rilis resmi dipicu oleh tag `vMAJOR.MINOR.PATCH` pada commit di riwayat `main`. Versi tag harus cocok dengan `versionName`. Gunakan `versionCode` yang lebih tinggi untuk pembaruan.
- Workflow memverifikasi tanda tangan dengan `apksigner` dan mencocokkan sertifikat dengan APK rilis v1.4.6. Jika pemilik merotasi kunci, tinjau perubahan fingerprint dan kompatibilitas pembaruan Android sebelum merilis.
- Rilis baru menyertakan berkas `.apk.sha256`. Untuk memeriksa APK yang sudah diunduh, simpan keduanya dalam folder yang sama dan jalankan `sha256sum -c NAMA_APK.apk.sha256`. Untuk memeriksa sertifikat, jalankan `apksigner verify --verbose --print-certs NAMA_APK.apk`.
