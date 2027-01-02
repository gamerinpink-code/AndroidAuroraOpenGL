import os
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

def render_aurora_base(size=512):
    # Aurora's new launcher mark: a crisp top-down starship silhouette
    # wrapped in a luminous aurora orbit. Keep the geometry bold so it
    # survives Android's circular/rounded adaptive-icon masks.
    base = Image.new("RGBA", (size, size), (3, 8, 22, 255))
    y, x = np.mgrid[0:size, 0:size].astype(np.float32)
    nx = (x - size * 0.5) / size
    ny = (y - size * 0.5) / size
    glow = np.exp(-((nx / 0.43) ** 2 + (ny / 0.38) ** 2) * 2.0)
    arr = np.zeros((size, size, 4), dtype=np.uint8)
    arr[..., 0] = (8 + glow * 12).astype(np.uint8)
    arr[..., 1] = (14 + glow * 24).astype(np.uint8)
    arr[..., 2] = (34 + glow * 54).astype(np.uint8)
    arr[..., 3] = 255
    base = Image.fromarray(arr, "RGBA")

    # Soft orbital aurora glow, followed by a sharp luminous sweep.
    glow_layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    gd = ImageDraw.Draw(glow_layer)
    box = (size * 0.12, size * 0.12, size * 0.88, size * 0.88)
    gd.arc(box, 205, 520, fill=(0, 224, 235, 170), width=int(size * 0.045))
    gd.arc((size * 0.17, size * 0.17, size * 0.83, size * 0.83),
           20, 185, fill=(168, 70, 255, 150), width=int(size * 0.035))
    base = Image.alpha_composite(base, glow_layer.filter(ImageFilter.GaussianBlur(int(size * 0.035))))
    base = Image.alpha_composite(base, glow_layer)

    # Ship is drawn as a clean top view: twin nacelles, swept pylons,
    # saucer/primary hull and a compact secondary hull.
    ship_glow = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    sd = ImageDraw.Draw(ship_glow)
    cyan = (72, 235, 255, 255)
    ice = (205, 244, 255, 255)
    hull = (28, 62, 91, 255)
    hull_hi = (92, 160, 190, 255)
    # Nacelles
    sd.rounded_rectangle((size*.19, size*.34, size*.81, size*.43),
                         radius=int(size*.045), fill=hull, outline=ice, width=int(size*.012))
    sd.rounded_rectangle((size*.19, size*.57, size*.81, size*.66),
                         radius=int(size*.045), fill=hull, outline=ice, width=int(size*.012))
    # Glowing nacelle strips
    sd.rounded_rectangle((size*.27, size*.365, size*.73, size*.405),
                         radius=int(size*.018), fill=(0, 218, 245, 245))
    sd.rounded_rectangle((size*.27, size*.595, size*.73, size*.635),
                         radius=int(size*.018), fill=(0, 218, 245, 245))
    # Pylons and central engineering hull
    sd.polygon([(size*.40,size*.39),(size*.47,size*.46),(size*.53,size*.46),(size*.60,size*.39),
                (size*.64,size*.42),(size*.56,size*.53),(size*.44,size*.53),(size*.36,size*.42)],
               fill=hull_hi, outline=ice)
    sd.polygon([(size*.40,size*.61),(size*.47,size*.54),(size*.53,size*.54),(size*.60,size*.61),
                (size*.56,size*.49),(size*.44,size*.49)], fill=hull, outline=ice)
    # Saucer hull, with a pointed forward profile
    sd.polygon([(size*.50,size*.19),(size*.62,size*.30),(size*.66,size*.46),
                (size*.60,size*.56),(size*.40,size*.56),(size*.34,size*.46),
                (size*.38,size*.30)], fill=hull, outline=ice)
    sd.ellipse((size*.405,size*.29,size*.595,size*.49), fill=(45,105,137,255),
               outline=(155,225,242,255), width=int(size*.012))
    sd.ellipse((size*.46,size*.34,size*.54,size*.43), fill=(7,25,48,255),
               outline=cyan, width=int(size*.009))
    # Forward impulse point and tiny windows
    sd.polygon([(size*.50,size*.19),(size*.475,size*.26),(size*.525,size*.26)], fill=cyan)
    for yy in (0.455, 0.545):
        for xx in (0.445,0.472,0.5,0.528,0.555):
            sd.ellipse((size*(xx-.006),size*(yy-.006),size*(xx+.006),size*(yy+.006)),
                       fill=(180,248,255,235))
    base = Image.alpha_composite(base, ship_glow.filter(ImageFilter.GaussianBlur(int(size*.025))))
    base = Image.alpha_composite(base, ship_glow)
    return base

def main():
    base_icon = render_aurora_base(512)

    densities = {
        "mipmap-mdpi": 48,
        "mipmap-hdpi": 72,
        "mipmap-xhdpi": 96,
        "mipmap-xxhdpi": 144,
        "mipmap-xxxhdpi": 192,
    }
    for folder, px in densities.items():
        out_dir = f"app/src/main/res/{folder}"
        os.makedirs(out_dir, exist_ok=True)
        resized = base_icon.resize((px, px), Image.Resampling.LANCZOS)
        resized.save(f"{out_dir}/ic_launcher.png")
        resized.save(f"{out_dir}/ic_launcher_round.png")

    # Android TV Leanback Banner (320x180)
    banner_dir = "app/src/main/res/drawable-xhdpi"
    os.makedirs(banner_dir, exist_ok=True)
    banner = Image.new("RGBA", (320, 180), (0, 0, 0, 255))
    icon_tile = base_icon.resize((168, 168), Image.Resampling.LANCZOS)
    banner.paste(icon_tile, ((320 - 168) // 2, (180 - 168) // 2), icon_tile)
    banner.save(f"{banner_dir}/tv_banner.png")
    print("Generated all mipmap icons and 320x180 tv_banner.png successfully.")

if __name__ == "__main__":
    main()
