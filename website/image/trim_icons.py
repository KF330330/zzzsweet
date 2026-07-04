from PIL import Image
import os

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
OUTPUT_DIR = os.path.join(SCRIPT_DIR, 'icons')

MAPPING = {
    'Gemini_Generated_Image_9l7yg79l7yg79l7y.png': 'icon-lock-timer.png',
    'key_optimized.png': 'icon-key.png',
    'Gemini_Generated_Image_kbdrczkbdrczkbdr (1).png': 'icon-email-shield.png',
    'Gemini_Generated_Image_7oy6dc7oy6dc7oy6.png': 'icon-moon-bell.png',
    'Gemini_Generated_Image_l7pybal7pybal7py.png': 'icon-unlock.png',
    'Gemini_Generated_Image_kmxcaokmxcaokmxc.png': 'icon-cloud-sync.png',
}

os.makedirs(OUTPUT_DIR, exist_ok=True)

for src_name, dst_name in MAPPING.items():
    src_path = os.path.join(SCRIPT_DIR, src_name)
    img = Image.open(src_path).convert('RGBA')

    orig_w, orig_h = img.size

    # Only crop to content bounding box, keep original resolution
    bbox = img.getbbox()
    if bbox:
        img = img.crop(bbox)

    w, h = img.size
    img.save(os.path.join(OUTPUT_DIR, dst_name), optimize=True)
    print(f'{src_name} ({orig_w}x{orig_h}) -> icons/{dst_name} ({w}x{h})')

print('Done.')
