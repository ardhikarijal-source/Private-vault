<div align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="branding/logo_putih_transparan.png">
    <img src="branding/logo_hitam_transparan.png" width="160" alt="Logo Dhika App">
  </picture>
  <h1>Dhika App</h1>
  <p>Brankas pribadi untuk foto, video, dan komik CBZ di Android.</p>
  <p><strong><a href="https://github.com/ardhikarijal-source/Private-vault/releases/latest">Unduh APK resmi</a></strong> · <a href="#pemasangan-dan-pembaruan">Panduan pemasangan</a> · <a href="#verifikasi-apk">Verifikasi APK</a></p>
</div>

## Di dalam brankas

| Fitur | Kegunaan |
| --- | --- |
| Akses pribadi | Buka brankas dengan PIN atau biometrik pada perangkat yang mendukungnya. |
| Koleksi terenkripsi | Simpan foto, video, dan arsip komik CBZ di perangkat. |
| Penampil media | Lihat foto, putar video, dan baca halaman komik dari dalam aplikasi. |
| Pencarian | Temukan kembali item dalam koleksi brankas. |

## Pemasangan dan pembaruan

1. Pada perangkat dengan **Android 8.0 atau lebih baru**, unduh APK bertanda tangan dari [rilis terbaru](https://github.com/ardhikarijal-source/Private-vault/releases/latest).
2. Buka APK dan ikuti hasil pemeriksaan Play Protect saat memasang aplikasi.
3. Untuk memperbarui aplikasi, pasang APK rilis dengan tanda tangan yang sama. Dhika App dapat memberi tahu saat versi baru tersedia dan membuka halaman rilisnya.

> [!IMPORTANT]
> Menghapus aplikasi atau data aplikasi juga menghapus brankas lokal. Jika Android menolak pembaruan karena sertifikat berbeda, buat dan verifikasi cadangan brankas sebelum mempertimbangkan pemasangan ulang.

## Verifikasi APK

Unduh APK beserta berkas `.apk.sha256` dari rilis yang sama. Simpan keduanya dalam satu folder, buka terminal di folder itu, lalu ganti `NAMA_APK` dengan nama berkas unduhan.

```sh
# Periksa kecocokan checksum
sha256sum -c NAMA_APK.apk.sha256

# Periksa tanda tangan dan tampilkan informasi sertifikat
apksigner verify --verbose --print-certs NAMA_APK.apk
```

<details>
<summary><strong>Untuk pengembang · Build dan rilis</strong></summary>

- Buka [Actions → Build APK](https://github.com/ardhikarijal-source/Private-vault/actions/workflows/build.yml) untuk melihat hasil build debug. Artefak **DhikaApp-debug-apk** digunakan untuk pengujian.
- Rilis resmi dipicu oleh tag `vMAJOR.MINOR.PATCH` pada commit di riwayat `main`. Versi tag harus cocok dengan `versionName`. Gunakan `versionCode` yang lebih tinggi untuk pembaruan.
- Workflow memverifikasi tanda tangan dengan `apksigner` dan mencocokkan sertifikat dengan APK rilis v1.4.6. Jika pemilik merotasi kunci, tinjau perubahan fingerprint dan kompatibilitas pembaruan Android sebelum merilis.
- Jika Play Protect menandai APK rilis dan pengembang menduga hasilnya keliru, gunakan [jalur banding Play Protect](https://support.google.com/googleplay/answer/2812853).

</details>
