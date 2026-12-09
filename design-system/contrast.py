#!/usr/bin/env python3
"""
记得吃药 · 设计系统对比度审计脚本
WCAG 2.1 相对亮度算法。运行: python3 contrast.py
用途: 新增配色时验证对比度是否达到 AA(4.5) / AA-large(3) / AAA(7)。
"""
import sys


def lum(hex_color: str) -> float:
    h = hex_color.lstrip('#')
    rgb = [int(h[i:i + 2], 16) / 255 for i in (0, 2, 4)]
    lin = [x / 12.92 if x <= 0.03928 else ((x + 0.055) / 1.055) ** 2.4 for x in rgb]
    return 0.2126 * lin[0] + 0.7152 * lin[1] + 0.0722 * lin[2]


def ratio(a: str, b: str) -> float:
    l1, l2 = sorted([lum(a), lum(b)], reverse=True)
    return (l1 + 0.05) / (l2 + 0.05)


def grade(r: float) -> str:
    if r >= 7:
        return 'AAA'
    if r >= 4.5:
        return 'AA'
    if r >= 3:
        return 'AA-large'
    return 'FAIL'


def blend(fg: str, alpha: int, bg: str) -> str:
    """模拟 shade(color, alpha) 叠加在 bg 上的结果 (alpha 0-255)。"""
    f = [int(fg.lstrip('#')[i:i + 2], 16) for i in (0, 2, 4)]
    b = [int(bg.lstrip('#')[i:i + 2], 16) for i in (0, 2, 4)]
    a = alpha / 255
    return '#' + ''.join(f'{round(b[i] + (f[i] - b[i]) * a):02X}' for i in range(3))


SURFACE = '#131A23'

PAIRS = [
    ('text / bg', '#E9F0F8', '#080B10'),
    ('text / surface', '#E9F0F8', SURFACE),
    ('text / surface2', '#E9F0F8', '#1A232E'),
    ('text2 / bg', '#A9B8C9', '#080B10'),
    ('text2 / surface', '#A9B8C9', SURFACE),
    ('text2 / surface2', '#A9B8C9', '#1A232E'),
    ('muted / bg', '#77879A', '#080B10'),
    ('muted / surface', '#77879A', SURFACE),
    ('muted / surface2', '#77879A', '#1A232E'),
    ('mint / bg', '#3DDC97', '#080B10'),
    ('mint / surface', '#3DDC97', SURFACE),
    ('onMint / mint', '#04231A', '#3DDC97'),
    ('amber / surface', '#FFB020', SURFACE),
    ('blue / surface', '#5AA9FF', SURFACE),
    ('red / surface', '#FF6B6B', SURFACE),
    ('purple / surface', '#B98CFF', SURFACE),
    ('white / red(badge)', '#FFFFFF', '#FF6B6B'),
]

CHIPS = [
    ('taken', '#3DDC97', 34),
    ('pending', '#FFB020', 40),
    ('snoozed', '#5AA9FF', 34),
    ('missed', '#FF6B6B', 34),
    ('skipped', '#77879A', 30),
]


def main():
    print('=== 文本 / 语义配色 ===')
    for name, fg, bg in PAIRS:
        r = ratio(fg, bg)
        print(f'{name:22} {r:5.2f}  {grade(r)}')
    print('\n=== 状态 chip (fg / shade over surface) ===')
    for name, fg, a in CHIPS:
        bg = blend(fg, a, SURFACE)
        r = ratio(fg, bg)
        print(f'{name:10} {fg} / {bg}  {r:5.2f}  {grade(r)}')

    if len(sys.argv) == 3:
        r = ratio(sys.argv[1], sys.argv[2])
        print(f'\n自定义: {sys.argv[1]} / {sys.argv[2]} = {r:.2f} {grade(r)}')


if __name__ == '__main__':
    main()
