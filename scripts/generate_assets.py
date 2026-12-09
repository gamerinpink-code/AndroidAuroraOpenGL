import os
import numpy as np
from PIL import Image, ImageDraw, ImageFont, ImageFilter

def render_aurora_base(size=512):
    y, x = np.mgrid[0:size, 0:size].astype(np.float32) / size
    img = np.zeros((size, size, 3), dtype=np.float32)

    # Three overlapping flowing aurora ribbons (emerald, cyan, violet)
    ribbons = [
        (0.46, 0.11, 7.5, 0.0,  np.array([0.05, 0.95, 0.62]), 0.024),
        (0.52, 0.13, 6.2, 1.4,  np.array([0.12, 0.65, 1.00]), 0.028),
        (0.58, 0.10, 8.2, 2.7,  np.array([0.68, 0.18, 0.96]), 0.026),
    ]

    for base_y, amp, freq, phase, color, width in ribbons:
        curve = base_y - (x - 0.5) * 0.35 + amp * np.sin(x * freq + phase)
        dist = np.abs(y - curve)
        core = np.exp(-(dist ** 2) / (2.0 * (width * 0.45) ** 2))
        glow = np.exp(-(dist ** 2) / (2.0 * (width * 2.2) ** 2)) * 0.55
        intensity = (core + glow)[..., None]
        img += intensity * color

    img = np.clip(img * 255.0, 0, 255).astype(np.uint8)
    pil_img = Image.fromarray(img, mode="RGB").convert("RGBA")

    # Add glowing "AoM" monogram in the bottom-right corner
    glow_layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    draw = ImageDraw.Draw(glow_layer)
    try:
        font = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", int(size * 0.15))
    except Exception:
        font = ImageFont.load_default()

    text = "AoM"
    bbox = draw.textbbox((0, 0), text, font=font)
    tw, th = bbox[2] - bbox[0], bbox[3] - bbox[1]
    tx, ty = size - tw - int(size * 0.07), size - th - int(size * 0.08)

    draw.text((tx, ty), text, font=font, fill=(40, 240, 210, 220))
    blurred_glow = glow_layer.filter(ImageFilter.GaussianBlur(radius=int(size * 0.02)))
    pil_img = Image.alpha_composite(pil_img, blurred_glow)

    crisp_draw = ImageDraw.Draw(pil_img)
    crisp_draw.text((tx, ty), text, font=font, fill=(235, 252, 255, 255))
    return pil_img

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
