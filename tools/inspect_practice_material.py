"""List available literal/normalized flying-character material before adding keys."""
import json
from pathlib import Path
from game_content import verse_material

ROOT = Path(__file__).resolve().parents[1]
if __name__ == '__main__':
    works = json.loads((ROOT / 'data/source/catalog.json').read_text(encoding='utf-8'))['works']
    poets = json.loads((ROOT / 'data/source/poets.json').read_text(encoding='utf-8'))['poets']
    clauses, _ = verse_material(works, poets)
    for char in '花月春山水风雨雪酒云江秋夏冬日星天夜霞河湖海泉川松竹梅兰菊柳荷桃草叶鸟鱼雁燕鹤鹭蝉虫舟帆桥楼城关乡家人客梦情思愁心归别剑霜露烟沙石路书琴灯茶':
        count = sum(char in text for text in clauses)
        print(f'{char}: {count}')
