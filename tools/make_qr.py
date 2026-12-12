"""Makes the README's download QR codes: python3 tools/make_qr.py (needs: pip install qrcode pillow)."""
import qrcode

BASE = "https://github.com/pazport/flixgoplxy/releases/latest/download/"
CODES = {
    "docs/qr-android.png": BASE + "FlixGoPlxy.apk",
    "docs/qr-roku.png": BASE + "FlixGoPlxy-Roku.zip",
    # Shown by the Roku channel when an update is out.
    "roku/images/qr_roku.png": BASE + "FlixGoPlxy-Roku.zip",
}

for path, url in CODES.items():
    qr = qrcode.QRCode(error_correction=qrcode.constants.ERROR_CORRECT_M, box_size=8, border=4)
    qr.add_data(url)
    qr.make(fit=True)
    # Dark on white: phone cameras read this reliably, in light or dark README themes.
    qr.make_image(fill_color="black", back_color="white").save(path)
    print(f"{path}: {url}")
