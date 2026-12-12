"""Makes the README's download QR code: python3 tools/make_qr.py (needs: pip install qrcode pillow)."""
import qrcode

URL = "https://github.com/pazport/flixgoplxy/releases/latest/download/FlixGoPlxy.apk"

qr = qrcode.QRCode(error_correction=qrcode.constants.ERROR_CORRECT_M, box_size=8, border=4)
qr.add_data(URL)
qr.make(fit=True)
# Dark on white: phone cameras read this reliably, in light or dark README themes.
qr.make_image(fill_color="black", back_color="white").save("docs/qr-android.png")
print("docs/qr-android.png:", URL)
