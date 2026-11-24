#!/usr/bin/env python3
"""Genera AstroCard, AstroCard Global y Lemon Card, más sus logos en Android."""

from pathlib import Path
from xml.etree import ElementTree as ET

from fontTools.pens.basePen import BasePen
from fontTools.svgLib.path import parse_path

from card_art_common import mastercard
from gen_bcp_visa_qore import H, RES_DIR, W, WHITE, Gradient, Node, Path as Shape, circle, contactless, rrect, visa_logo
from gen_transport import plate, word, write_pair


# Contornos oficiales: AstroPay (/cards, logo de navegación) y Lemon (kit de prensa Perú).
ASTRO_OUTLINE = "M94.8364 16.5658C94.764 23.9205 91.4967 27.5986 85.0312 27.5986C78.5658 27.5986 75.2246 23.8382 75.2246 16.3172C75.2246 8.79629 78.4935 5.03583 85.0312 5.03583C91.569 5.03583 94.8379 8.79629 94.8379 16.3172V16.5658H94.8364ZM85.0297 9.78431C82.338 9.78431 80.9913 11.9614 80.9913 16.3156V16.5421C81.039 20.7443 82.3841 22.847 85.0297 22.847C87.6753 22.847 89.0681 20.6699 89.0681 16.3156C89.0681 11.9614 87.7215 9.78431 85.0297 9.78431ZM102.913 13.9406H106.952C109.643 13.9406 110.99 12.457 110.99 9.48664C110.99 6.51626 109.643 5.03266 106.952 5.03266H102.913V13.939V13.9406ZM106.952 0.28418C113.489 0.28418 116.758 3.35272 116.758 9.48822C116.758 15.6237 113.489 18.6923 106.952 18.6923H102.913V27.0049H97.1449V0.28418H106.952ZM74.0703 5.628V10.9718C70.2243 10.3781 68.3021 11.7635 68.3021 15.1281V27.0033H62.5338V5.628H68.3021V8.39254C70.2705 4.83474 74.0703 5.628 74.0703 5.628ZM56.1869 1.4717V5.628H60.2253V10.3781H56.1869V19.2844C56.1869 22.0015 57.4812 23.0987 60.0714 22.5731L60.2253 22.5398V27.0033L60.0468 27.0524C58.7186 27.3912 50.4186 29.1171 50.4186 19.2844V10.3781H47.5345V5.628H50.4186L52.1485 1.4717H56.1869ZM130.025 12.0232C129.963 10.3274 128.758 9.95214 127.153 9.90306C125.223 9.96164 124.067 10.5158 123.682 11.5656H118.49C118.49 8.00303 121.374 5.03424 127.142 5.03424C131.841 5.03424 135.817 7.27786 135.796 11.5656L135.793 12.7198L135.796 27.0033H130.028V24.3765C128.778 26.9099 125.761 27.597 123.682 27.597C120.875 27.597 117.337 25.8158 117.337 21.0657C117.337 12.3905 130.028 15.2025 130.028 12.1593L130.025 12.0232ZM130.026 17.5032C129.517 18.8047 123.104 18.0352 123.104 21.0657C123.104 24.2562 130.026 23.4407 130.026 19.8782V17.5032ZM27.9197 12.1593C27.9027 8.92138 30.2805 5.03424 36.8614 5.03424C42.6297 5.03424 45.3122 8.00303 45.8031 11.5656H40.4519C39.8933 10.4572 38.6959 9.90306 36.8614 9.90306C33.3155 9.90306 33.2909 13.0413 36.7183 13.6208L36.8614 13.6429C42.4696 14.2367 45.7831 16.5737 45.8031 20.472C45.82 23.7099 43.4423 27.597 36.8614 27.597C31.0931 27.597 28.4106 24.6283 27.9197 21.0657H33.2709C33.8295 22.1741 35.0269 22.7282 36.8614 22.7282C40.4566 22.7282 40.4319 19.5029 36.8614 18.9868C31.2532 18.393 27.9397 16.056 27.9197 12.1578V12.1593ZM138.651 34.1284C143.646 34.9961 147.346 32.2394 149.747 25.8601L157.688 5.628H151.557L146.965 17.329L142.372 5.628H136.15L143.863 25.2806C142.589 28.2985 140.896 29.6712 138.786 29.3989L138.651 29.3799V34.13V34.1284ZM14.1901 8.18987L9.95006 18.9883C12.1539 18.032 14.5764 17.5032 17.1188 17.5032C17.3635 17.5032 17.6082 17.5079 17.8514 17.5174L14.1901 8.18987ZM0.583571 27.0033L11.0705 0.28418H17.3081L27.7966 27.0033H21.5743L19.8167 22.524C18.9441 22.3466 18.0422 22.2532 17.1188 22.2532C13.0235 22.2532 9.34368 24.0836 6.80892 26.9922L6.8043 27.0033H0.582031H0.583571Z"
LEMON_OUTLINE = "M79.5 0C35.888 0 0 35.888 0 79.5S35.888 159 79.5 159 159 123.112 159 79.5C158.962 35.902 123.098.038 79.5 0m41.7 83.2a5.9 5.9 0 0 1-1.7 1 9 9 0 0 1-2.2.6 15.1 15.1 0 0 1-5.2-.1 33.9 33.9 0 0 1-11-4.4 66 66 0 0 1-9.9-7.5q-2.2-2.1-4.5-4.5c-1.4-1.5-2.9-3.2-4.2-4.9a1.706 1.706 0 0 0-2.3-.4 1.787 1.787 0 0 0-.6 2.4c1.2 1.9 2.5 3.7 3.8 5.5s2.8 3.5 4.3 5.2a67 67 0 0 0 10 9.2 40.6 40.6 0 0 0 12.6 6.4c1.545.405 3.115.706 4.7.9a1.166 1.166 0 0 1 1.1 1.3.76.76 0 0 1-.2.5 61.3 61.3 0 0 1-9.4 12.1c-11.1 11.1-25.3 17.2-38.2 17.2a34.8 34.8 0 0 1-15.6-3.4l-1.1-.5a1.27 1.27 0 0 0-1.2 0l-1 .7a10.16 10.16 0 0 1-5.5 1.7 5.72 5.72 0 0 1-4.4-1.7c-2.1-2.1-2.2-6.1-.1-9.6l.6-1.1a1.27 1.27 0 0 0 0-1.2l-.6-1.1c-5.5-10.4-5.1-24.1.5-36.8a1.2 1.2 0 0 1 1.6-.6.9.9 0 0 1 .6.6 46 46 0 0 0 4.2 7.9A62.3 62.3 0 0 0 55 89.1a54 54 0 0 0 5 4.5c1.7 1.4 3.5 2.8 5.3 4.1.3.233.67.36 1.05.36.938 0 1.71-.772 1.71-1.71 0-.527-.244-1.026-.66-1.35-1.6-1.4-3.2-2.9-4.7-4.4s-2.9-3.1-4.3-4.7a64.4 64.4 0 0 1-7-10.3 32.2 32.2 0 0 1-3.7-11.2c-.3-1.72-.3-3.48 0-5.2q.283-1.024.7-2l.4-.6a48 48 0 0 1 3.7-4c16.3-16.4 39-21.8 55-13.2l1.2.6a1.27 1.27 0 0 0 1.2 0l1.1-.7c3.7-2.4 7.9-2.5 10.2-.2s2.2 6.7-.4 10.5l-.8 1a1.29 1.29 0 0 0-.1 1.2l.6 1.2c4.1 8.7 4.3 19.5.7 30.2"
ASTRO_INK = "#093535"
LEMON_GREEN = "#00DF1A"
LEMON_SKIN = "#A3CC33"
LEMON_NAVY = "#020B19"


class ShapePen(BasePen):
    """Normaliza los contornos SVG a los segmentos absolutos del exportador."""

    def __init__(self):
        super().__init__(None)
        self.shape = Shape()

    def _moveTo(self, point):
        self.shape.M(*point)

    def _lineTo(self, point):
        self.shape.L(*point)

    def _curveToOne(self, control1, control2, end):
        self.shape.C(*control1, *control2, *end)

    def _closePath(self):
        self.shape.Z()


def outline(data, x, y, scale):
    pen = ShapePen()
    parse_path(data, pen)
    return pen.shape.transform(scale, 0, 0, scale, x, y)


def astro_logo(x, y, width, ink):
    return Node("AstroPay", outline(ASTRO_OUTLINE, x, y, width / 158), fill=ink, even_odd=True)


def lemon_logo(x, y, width, ink):
    return Node("Lemon", outline(LEMON_OUTLINE, x, y, width / 159), fill=ink)


def brand_icon(key, background, logo):
    namespace = "http://schemas.android.com/apk/res/android"
    ET.register_namespace("android", namespace)
    def attrs(**values):
        return {f"{{{namespace}}}{k}": v for k, v in values.items()}
    root = ET.Element("vector", attrs(width="48dp", height="48dp", viewportWidth="96", viewportHeight="96"))
    ET.SubElement(root, "path", attrs(fillColor=background, pathData="M0 0H96V96H0Z"))
    ET.SubElement(root, "path", attrs(
        fillColor=logo.fill, pathData=logo.path.d(), fillType="evenOdd" if logo.even_odd else "nonZero",
    ))
    ET.indent(root, space="    ")
    destination = Path(RES_DIR).parent / "drawable" / f"ic_brand_{key}.xml"
    ET.ElementTree(root).write(destination, encoding="utf-8", xml_declaration=True)


def astro_front(global_card):
    name = "AstroCard Global" if global_card else "AstroCard"
    color = WHITE if global_card else ASTRO_INK
    nodes = [astro_logo(61, 89, 597 if global_card else 410, color)]
    if global_card:
        nodes += [word("GLOBAL", 1007, 111, 130, 24, bold=False), *visa_logo(x=941, y=615, h=75)]
        colors = ("#083334", "#0D5657", "#073235")
    else:
        nodes += mastercard(x=985, y=638, radius=48)
        colors = ("#FAFBF8", "#F3F7F4")
    face = plate(name + " · anverso", "Arte publicado por AstroPay, adaptado sin datos de demostración.", colors, nodes)
    if global_card:
        face.gradients[0] = Gradient("fondo", 0, 0, W, 0, [(0, colors[0], 1), (0.51, colors[1], 1), (1, colors[2], 1)])
    return face


def chip_and_contactless():
    body = [
        Node("Chip", rrect(87, 179, 139, 105, 19), fill="#D4D6BF", stroke="#979A88", stroke_width=3),
        Node("Chip-interior", rrect(133, 199, 46, 65, 10), stroke="#929484", stroke_width=3),
        Node("Chip-conexiones", Shape().M(87, 210).L(135, 210).M(87, 251).L(133, 251)
             .M(178, 210).L(226, 210).M(179, 251).L(226, 251).M(155, 179).L(155, 199)
             .M(155, 264).L(155, 284), stroke="#929484", stroke_width=3),
    ]
    return body + contactless(scale=0.80, ox=254, oy=229)


def lemon_front():
    # El original peruano usa orientación vertical. Se recompone en ID-1 horizontal.
    nodes = [
        Node("Lima-superior", Shape().M(0, 0).L(283, 0).C(275, 78, 145, 106, 110, 146)
             .C(124, 79, 36, 96, 0, 125).Z(), fill=LEMON_SKIN),
        Node("Lima-inferior", Shape().M(0, 672).C(153, 674, 187, 755, 398, H).L(0, H).Z(), fill=LEMON_SKIN),
        Node("Lima-derecha", Shape().M(993, 0).L(W, 0).L(W, 164).C(1150, 120, 1041, 111, 993, 0).Z(), fill=LEMON_SKIN),
        Node("Remolino-exterior", Shape().M(276, 24).C(492, -102, 943, 33, 1017, 250)
             .C(1095, 479, 898, 690, 676, 737).C(444, 791, 294, 643, 255, 585)
             .C(523, 752, 805, 572, 817, 361).C(827, 174, 527, 55, 276, 24).Z(), fill="#064153"),
        Node("Remolino-interior", Shape().M(286, 530).C(179, 398, 227, 262, 424, 176)
             .C(569, 112, 735, 168, 789, 302).C(684, 225, 513, 231, 427, 330)
             .C(354, 420, 379, 527, 510, 622).C(406, 617, 342, 590, 286, 530).Z(), fill="#07536A"),
        Node("Remolino-destello", Shape().M(742, 567).C(790, 527, 898, 456, 892, 365)
             .C(916, 394, 917, 424, 909, 457).C(890, 519, 805, 581, 742, 567).Z(), fill="#096379"),
        lemon_logo(437, 235, 309, LEMON_SKIN),
        *chip_and_contactless(),
        Node("Bitcoin-fondo", circle(91, 659, 30), fill=WHITE),
        word("B", 80, 643, 21, 29, LEMON_NAVY, id="Bitcoin"),
        Node("Bitcoin-barras", Shape().M(88, 639).L(88, 677).M(96, 639).L(96, 677), stroke=LEMON_NAVY, stroke_width=2.5),
        Node("Ethereum", Shape().M(172, 624).L(195, 660).L(172, 674).L(150, 660).Z()
             .M(151, 666).L(172, 680).L(193, 666).L(172, 696).Z(), fill=WHITE),
        *visa_logo(x=951, y=617, h=77),
    ]
    return plate("Lemon Card · anverso", "Lemon Card Visa Perú; remolino, emblema y chip del arte de lanzamiento.", (LEMON_NAVY, "#061322"), nodes)


def wallet_back(name, logo, colors, network):
    # Aproximación: las referencias de producto publican el anverso o la vista virtual.
    nodes = [
        Node("Banda-magnética", rrect(-1, 111, W + 2, 123, 0), fill="#151C24"),
        Node("Panel-firma", rrect(74, 286, 746, 77, 7), fill="#EDF3F3"),
        Node("Panel-separador", rrect(74, 619, 1064, 2, 1), fill=WHITE, fill_alpha=0.26),
        logo,
        *(visa_logo(x=952, y=642, h=64) if network == "visa" else mastercard(x=967, y=640, radius=43)),
    ]
    return plate(name + " · reverso", "Aproximación vectorial sin datos de cuenta ni códigos de seguridad.", colors, nodes)


if __name__ == "__main__":
    write_pair("astropay", astro_front(False), wallet_back(
        "AstroCard", astro_logo(75, 420, 259, WHITE), ("#365350", "#143836"), "mastercard",
    ))
    write_pair("astropay-global", astro_front(True), wallet_back(
        "AstroCard Global", astro_logo(75, 420, 259, WHITE), ("#0A4C4F", "#062B2C"), "visa",
    ))
    write_pair("lemon", lemon_front(), wallet_back(
        "Lemon Card", lemon_logo(75, 403, 83, LEMON_GREEN), (LEMON_NAVY, "#073949"), "visa",
    ))
    brand_icon("astropay", ASTRO_INK, astro_logo(7, 39, 82, WHITE))
    brand_icon("lemon", "#121212", lemon_logo(19, 19, 58, LEMON_GREEN))
