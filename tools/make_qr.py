"""Makes the README's download QR codes: python3 tools/make_qr.py (needs: pip install qrcode pillow)."""
import qrcode

# The short GitHub Pages links (always the newest release): smaller, easier-to-scan codes.
BASE = "https://pazport.github.io/StreamGo/"
CODES = {
    "docs/qr-android.png": BASE + "a.apk",
    "docs/qr-roku.png": BASE + "r.zip",
    # iPhones can't install an app file straight from a download: this opens the instructions.
    "docs/qr-ios.png": "https://github.com/pazport/StreamGo#iphone-and-ipad",
    # Shown by the Roku channel when an update is out.
    "roku/images/qr_roku.png": BASE + "r.zip",
}

for path, url in CODES.items():
    qr = qrcode.QRCode(error_correction=qrcode.constants.ERROR_CORRECT_M, box_size=8, border=4)
    qr.add_data(url)
    qr.make(fit=True)
    # Dark on white: phone cameras read this reliably, in light or dark README themes.
    qr.make_image(fill_color="black", back_color="white").save(path)
    print(f"{path}: {url}")
