#!/usr/bin/env python3
"""Redibuja las tarjetas de transporte de Lima. Ejecutar: python scripts/cards/gen_transport.py."""

from pathlib import Path

from gen_bcp_latam import text_path
from gen_bcp_visa_qore import Path as Shape
from gen_bcp_visa_qore import (
    CORNER, DESIGN_DIR, H, RES_DIR, W, WHITE, Gradient, Node, Scene, arc, circle,
    contactless, poly, rrect, skew_x, write_svg, write_vector_drawable,
)


def write_pair(key, front, back):
    """Escribe los mismos contornos en SVG y en el formato de Android."""
    for side, scene in (("front", front), ("back", back)):
        write_svg(scene, str(Path(DESIGN_DIR) / key / (side + ".svg")))
        drawable = Path(RES_DIR).parent / "drawable"
        write_vector_drawable(scene, str(drawable / f"card_{key.replace('-', '_')}_{side}.xml"))


def plate(name, description, colors, nodes):
    stops = [(i / (len(colors) - 1), color, 1) for i, color in enumerate(colors)]
    gradient = Gradient("fondo", 0, 0, W, H, stops)
    return Scene(name, description, [gradient], [Node("Fondo", rrect(0, 0, W, H, CORNER), fill="url(#fondo)"), *nodes])


def word(label, x, y, width, height, color=WHITE, *, slant=0, bold=True, id=None):
    outline = text_path(label, x, y, width, height, bold=bold)
    return Node(id or label.lower().replace(" ", "-"), skew_x(outline, slant, y + height), fill=color)


def polygon(name, color, *points):
    return Node(name, poly(points), fill=color)


def linea1():
    # Vértices y colores del frente Azul Eterna, edición Premium.
    a, b, c, d, e, f, g, h, i = [(x, 0) for x in (0, 118, 440, 552, 635, 771, 792, 906, 1014)]
    j, k, l, m, n, o, p, q = (0, 106), (206, 131), (606, 104), (756, 118), (835, 119), (976, 124), (1213, 101), (1213, 262)
    r, s, t, u, v, w, x, y = (0, 201), (58, 306), (202, 360), (534, 296), (854, 307), (1053, 276), (1120, 472), (1008, 438)
    z, aa, ab, ac, ad, ae, af, ag = (0, 551), (52, 518), (361, 554), (524, 666), (569, 518), (641, 642), (848, 589), (1012, 643)
    ah, ai, aj, ak, al, am, an = (0, 766), (230, 766), (532, 766), (680, 766), (834, 766), (946, 766), (1134, 668)
    ar, at, br, bt, cr = (1213, 0), (1213, 348), (1213, 585), (1213, 766), (1102, 766)
    facets = [
        ("#17508E", a,j,k), ("#1C3566", a,b,k), ("#173B76", b,c,l,k),
        ("#194A8E", c,d,l), ("#2CB4DB", d,e,l), ("#299BC9", e,f,m,l),
        ("#1C559C", f,g,m), ("#29B8E1", g,h,n), ("#1C6BAB", h,i,o,n),
        ("#289ACE", i,ar,p,o), ("#32B8DC", o,p,w), ("#1AA5D2", w,p,q,x),
        ("#258AC2", x,q,at,br,an), ("#205995", j,r,s,k), ("#205CA0", r,z,s),
        ("#114887", s,k,t), ("#1C3A71", k,l,u,t), ("#175493", l,m,u),
        ("#1F599D", m,n,v,u), ("#217ABB", n,o,v), ("#287AB3", o,w,v),
        ("#205B9B", v,w,y), ("#1B87B8", w,x,y), ("#243B72", u,v,ad),
        ("#162B58", v,ae,ad), ("#0D4A90", v,af,ae), ("#1A5297", v,y,af),
        ("#164686", y,ag,af), ("#2689BD", y,x,an,ag), ("#1A5090", x,br,an),
        ("#295C99", z,aa,s), ("#24386D", s,aa,t), ("#203058", t,aa,ab),
        ("#223463", t,u,ab), ("#192548", u,ad,ab), ("#17264B", ab,ad,ac),
        ("#102447", ac,ad,ae), ("#152548", z,ah,aa), ("#19294D", aa,ah,ai,ab),
        ("#151E39", ab,ai,aj,ac), ("#1B2B53", ac,aj,ak,ae), ("#0E4685", ae,ak,af),
        ("#16386D", af,ak,al), ("#203468", af,al,am,ag), ("#19315F", ag,am,cr),
        ("#1B5597", ag,cr,bt,an), ("#153A6E", an,bt,br),
    ]
    nodes = [polygon(f"Faceta-{number}", shade, *points) for number, (shade, *points) in enumerate(facets)]
    nodes.extend([
        Node("Escudo-Línea-1", Shape().M(104, 103).C(129, 91, 173, 97, 202, 83)
             .C(217, 86, 221, 123, 220, 181).C(218, 219, 198, 227, 174, 203)
             .L(104, 157).C(85, 145, 86, 114, 104, 103).Z(), fill=WHITE),
        word("Línea", 112, 120, 90, 24, "#137539"),
        word("1", 176, 151, 25, 47, "#13823B"),
        word("Metro", 237, 152, 86, 23),
        word("de Lima", 237, 179, 105, 21),
        word("Club", 817, 144, 104, 40),
        word("Línea 1", 919, 135, 194, 54, slant=-12, id="Club-Línea-1"),
        Node("Cinta-premium", rrect(-35, 630, 510, 72, 11), fill="#0451A0"),
        word("Edición Premium", 120, 651, 307, 31, slant=-12),
        *contactless(cx=1035, cy=645),
        Node("Punto-sin-contacto", circle(1035, 645, 9), fill=WHITE),
    ])
    return plate("Línea 1 · anverso", "Azul Eterna, edición Premium. Referencia de Línea 1 Metro de Lima.", ("#142C5A", "#058BC0"), nodes)


def metropolitano_logo(x, y, scale, color):
    letter = Shape().M(9, 59).L(31, 18).L(47, 18).L(53, 43).L(74, 18).L(89, 18).L(76, 75)
    paths = [
        Node("Metropolitano-símbolo", circle(52, 47, 47), fill=color),
        Node("Metropolitano-M", letter, stroke=WHITE, stroke_width=8),
    ]
    for node in paths:
        node.path = node.path.transform(scale, 0, 0, scale, x, y)
        node.stroke_width *= scale
    return [*paths, word("etropolitano", x + 103 * scale, y + 35 * scale, 298 * scale, 39 * scale, color)]


def metropolitano():
    blue = "#0863A4"
    nodes = [
        Node("Barrido-amarillo", Shape().M(0, 0).L(624, 0).C(334, 48, 103, 276, 49, 718)
             .L(0, 718).Z(), fill="#F9CA08"),
        Node("Reflejo-amarillo", Shape().M(0, 0).L(258, 0).L(0, 173).Z(), fill="#FFE15F"),
        *metropolitano_logo(455, 133, 1.57, blue),
        word("TARIFA GENERAL", 874, 311, 241, 25, blue),
        Node("Escudo-Lima", poly([(67, 638), (112, 638), (109, 677), (90, 697), (71, 677)]), fill="#C39C54"),
        Node("Emblema-Lima", circle(90, 662, 11), fill="#2A5066"),
        word("Municipalidad Metropolitana", 124, 651, 253, 17, "#334155"),
        word("de Lima", 202, 675, 78, 16, "#334155", bold=False),
        Node("Marca-lima", circle(710, 666, 24), stroke="#43A8C6", stroke_width=11),
        Node("Marca-arco", arc(714, 666, 25, 30, 185), stroke="#E2AA1E", stroke_width=9),
        word("Lima CIUDAD PARA TODOS", 744, 660, 400, 22, "#32688B", bold=False),
    ]
    return plate("Metropolitano · anverso", "Edición tarifa general. Referencia de la Autoridad de Transporte Urbano.", ("#FEFFFF", "#F7F8FC"), nodes)


def lima_pass_title(x, y, width, height):
    lettering = Shape().M(10, 45).C(19, 14, 45, 3, 50, 15).C(54, 27, 31, 48, 22, 63)
    lettering.C(4, 88, 20, 101, 40, 92).C(55, 87, 64, 76, 75, 65)
    lettering.C(63, 94, 71, 96, 83, 85).L(102, 62).C(96, 76, 92, 87, 93, 89)
    lettering.C(103, 76, 112, 61, 121, 64).C(127, 69, 119, 81, 115, 88)
    lettering.C(132, 72, 138, 62, 147, 66).C(158, 71, 131, 96, 151, 92).L(165, 82)
    lettering.M(185, 64).C(168, 62, 154, 74, 159, 86).C(164, 99, 178, 91, 187, 68)
    lettering.C(182, 83, 182, 96, 193, 92).C(201, 89, 207, 80, 211, 75)
    lettering.M(79, 49).L(82, 47)
    lettering.M(246, 102).C(254, 71, 267, 41, 281, 25)
    lettering.M(250, 48).C(269, 7, 315, 13, 312, 37).C(309, 56, 288, 66, 258, 65)
    lettering.M(331, 65).C(315, 65, 301, 77, 306, 88).C(311, 99, 327, 91, 335, 69)
    lettering.C(333, 87, 326, 99, 343, 90).L(365, 69)
    lettering.C(378, 58, 384, 64, 366, 75).C(379, 81, 379, 91, 365, 97)
    lettering.C(351, 101, 351, 92, 358, 90).C(373, 89, 386, 83, 402, 70)
    lettering.C(415, 59, 423, 64, 404, 77).C(416, 83, 414, 94, 399, 99)
    lettering.C(386, 100, 388, 92, 394, 90).C(412, 90, 424, 84, 436, 73)
    return Node("Lima-Pass", lettering.transform(width / 440, 0, 0, height / 105, x, y),
                stroke=WHITE, stroke_width=14)


def lima_pass():
    shades = ("#004A9C", "#096BC6", "#004AAC")
    nodes = [lima_pass_title(310, 82, 748, 128)]
    # Personas y pictogramas de la edición general.
    people = [
        (235, 414, 0.78, "#9C4A3D", "#EB4B75", "#5AA4CE"),
        (307, 383, 0.95, "#B97551", "#4AB3E9", "#304F8D"),
        (390, 413, 0.82, "#DBA171", "#EFBE38", "#48408B"),
        (476, 378, 1.04, "#F3BF9A", "#965CCC", "#3479B7"),
        (567, 428, 0.83, "#D89168", "#50C9CC", "#234F79"),
        (643, 418, 0.94, "#B06744", "#7DBA50", "#5C6282"),
        (724, 452, 0.79, "#E5A982", "#C89ACB", "#66618F"),
        (795, 442, 0.78, "#F1BA95", "#EE79A4", "#894879"),
        (864, 472, 0.69, "#BE785A", "#AC527D", "#473966"),
    ]
    nodes += [
        Node("Andén", Shape().M(140, 625).C(335, 565, 710, 574, 960, 633)
             .C(838, 690, 304, 706, 140, 625).Z(), fill="#07387B"),
        Node("Asiento", rrect(621, 506, 310, 60, 17), fill="#7586AE"),
        Node("Patas-del-asiento", poly([(643, 562), (643, 632), (905, 632), (905, 560)], close=False), stroke="#46669D", stroke_width=15),
    ]
    for i, (x, y, scale, skin, top, legs) in enumerate(people):
        def placed(shape):
            return shape.transform(scale, 0, 0, scale, x, y)
        nodes.extend([
            Node(f"Persona-{i}-pelo", placed(circle(0, -40, 35)), fill="#372F52"),
            Node(f"Persona-{i}-cara", placed(circle(2, -31, 23)), fill=skin),
            Node(f"Persona-{i}-ropa", placed(rrect(-31, 1, 62, 115, 21)), fill=top),
            Node(f"Persona-{i}-brazos", placed(Shape().M(-27, 22).L(-44, 89).M(29, 23).L(48, 77)), stroke=skin, stroke_width=8),
            Node(f"Persona-{i}-piernas", placed(Shape().M(-16, 102).L(-24, 197).M(13, 106).L(24, 195)), stroke=legs, stroke_width=19),
            Node(f"Persona-{i}-calzado", placed(Shape().M(-37, 198).L(-15, 198).M(15, 198).L(39, 198)), stroke="#243059", stroke_width=8),
        ])
    for i, (cx, cy, radius) in enumerate([(1008, 413, 29), (1101, 475, 45), (971, 494, 33), (1043, 565, 40), (1139, 607, 34), (962, 647, 34)]):
        ink = "#745618"
        nodes.append(Node(f"Emoticono-{i}", circle(cx, cy, radius), fill="#F9D846", stroke="#B59128", stroke_width=4))
        for dx in (-0.33, 0.33):
            nodes.append(Node(f"Ojo-{i}-{dx}", circle(cx + radius * dx, cy - radius * 0.2, 3.8), fill=ink))
        nodes.append(Node(f"Sonrisa-{i}", arc(cx, cy, radius * 0.51, 15, 165), stroke=ink, stroke_width=4))
    return plate("Lima Pass · anverso", "Edición general. Referencia de la Autoridad de Transporte Urbano.", shades, nodes)


def atu_logo():
    mark = Shape().M(659, 418).L(712, 345).L(753, 345).L(805, 418).L(779, 418)
    mark.L(733, 368).L(703, 418).Z()
    mark.M(715, 345).L(829, 345).L(829, 366).L(803, 366).L(803, 419).L(782, 419).L(782, 366).L(730, 366).Z()
    mark.M(824, 345).L(845, 345).L(845, 383).C(845, 414, 877, 414, 877, 383)
    mark.L(877, 345).L(898, 345).L(898, 386).C(898, 435, 824, 435, 824, 386).Z()
    return [
        Node("ATU-signo", mark, fill=WHITE),
        word("AUTORIDAD", 910, 345, 174, 16),
        word("DE TRANSPORTE", 910, 364, 204, 15),
        word("URBANO PARA", 910, 383, 183, 15),
        word("LIMA Y CALLAO", 910, 401, 193, 15),
    ]


def tit():
    nodes = [
        polygon("Franja-general", "#13E3EC", (292, 0), (W, 0), (W, 354), (1101, 188), (194, 212)),
        polygon("Franja-inferior", "#11CEE6", (0, 629), (486, 627), (383, H), (0, H)),
        word("GENERAL", 327, 78, 214, 32),
        Node("Panel-MTC", rrect(67, 341, 507, 107, 4), fill=WHITE),
        Node("País-sello", rrect(78, 353, 77, 82, 2), fill="#F4EFE6"),
        Node("País", rrect(155, 353, 111, 82, 2), fill="#C53033"),
        Node("Ministerio-fondo", rrect(266, 353, 297, 82, 2), fill="#465963"),
        polygon("Escudo-Perú", "#8C783A", (88, 374), (144, 374), (137, 408), (116, 425), (95, 408)),
        word("PERÚ", 174, 382, 78, 20),
        word("Ministerio de Transportes", 280, 368, 254, 17),
        word("y Comunicaciones", 280, 397, 205, 16),
        *atu_logo(),
        word("Tarjeta Interoperable", 49, 669, 323, 20),
        word("de Transporte", 49, 700, 227, 20),
    ]
    for i, x in enumerate((490, 645, 799, 957, 1090)):
        y = (692, 673, 632, 616, 662)[i]
        nodes.extend([
            Node(f"Vehículo-{i}", rrect(x, y, 112, 83, 17), stroke="#39A8E1", stroke_width=6),
            Node(f"Ventanilla-{i}", rrect(x + 13, y + 12, 85, 38, 7), stroke="#39A8E1", stroke_width=5),
            Node(f"Faros-{i}", poly([(x + 21, y + 65), (x + 35, y + 65), (x + 77, y + 65), (x + 90, y + 65)], close=False), stroke="#39A8E1", stroke_width=4),
        ])
    return plate("Tarjeta Interoperable · anverso", "Tarifa general de la Línea 2. Referencias del material de la ATU y prensa.", ("#0B63BC", "#168FE3", "#0066CC"), nodes)


def transit_back(label, colors, ink=WHITE):
    # Aproximación: las referencias no muestran un reverso general completo y legible.
    nodes = [
        Node("Línea-inferior", rrect(56, 645, 1101, 2, 1), fill=ink, fill_alpha=0.35),
        word(label, 68, 84, 596 if len(label) > 18 else 408, 58, ink),
        word("Tarjeta de transporte", 69, 191, 353, 29, ink, bold=False),
        *contactless(cx=1091, cy=127, color=ink),
    ]
    return plate(label + " · reverso", "Aproximación vectorial del reverso. No contiene identificadores.", colors, nodes)


if __name__ == "__main__":
    write_pair("linea1", linea1(), transit_back("Línea 1", ("#102E60", "#15669C")))
    write_pair("metropolitano", metropolitano(), transit_back("Metropolitano", ("#FCFCFE", "#FFF0A9"), "#153F71"))
    write_pair("lima-pass", lima_pass(), transit_back("Lima Pass", ("#004894", "#0768BD")))
    write_pair("tit", tit(), transit_back("Tarjeta Interoperable", ("#005AAC", "#1096DD")))
