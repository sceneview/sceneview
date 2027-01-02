"""Rebuild SceneView's 120 × 60 × 24 mm desk tray with Python 3."""
from math import cos, pi, sin, tau
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo


def rim(radius, flutes):
    """Two semicircles joined by straight sides, counterclockwise from the front."""
    for sign in (1, -1):
        for i in range(160):
            angle = pi * (i / 160 - 0.5)
            r = radius - flutes * (1 - cos(tau * i / 8))
            yield sign * (30 + r * cos(angle)), sign * r * sin(angle)
        for i in range(104):
            y = radius - flutes * (1 - cos(tau * i / 8))
            yield sign * (30 - 60 * i / 104), sign * y


# Follow the wall up the outside, over the lip and down to the inside floor.
profile = [(28, 0, 0), (30, 2, 0.75), (30, 23, 0.75), (29, 24, 0.5),
           (27, 24, 0), (26.5, 23.5, 0), (26.5, 4, 0), (25, 2.5, 0)]
points = [(x, y, z) for radius, z, flutes in profile for x, y in rim(radius, flutes)]
count = len(points) // len(profile)
bottom = len(points)
last = bottom - count
points.extend([(0, 0, 0), (0, 0, 2.5)])
faces = []
for i in range(count):
    j = (i + 1) % count
    faces.extend([(bottom, j, i), (bottom + 1, last + i, last + j)])
    for offset in range(0, last, count):
        a, b = offset + i, offset + j
        faces.extend([(a, b, b + count), (a, b + count, a + count)])

vertices = ''.join(f'<vertex x="{x:.4f}" y="{y:.4f}" z="{z}"/>' for x, y, z in points)
triangles = ''.join(f'<triangle v1="{a}" v2="{b}" v3="{c}"/>' for a, b, c in faces)
parts = {
    '[Content_Types].xml': """<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
      <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
      <Default Extension="model" ContentType="application/vnd.ms-package.3dmanufacturing-3dmodel+xml"/>
    </Types>""",
    '_rels/.rels': """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
      <Relationship Id="rel1" Target="/3D/3dmodel.model" Type="http://schemas.microsoft.com/3dmanufacturing/2013/01/3dmodel"/>
    </Relationships>""",
    '3D/3dmodel.model': f"""<model unit="millimeter" xml:lang="en-US" xmlns="http://schemas.microsoft.com/3dmanufacturing/core/2015/02">
      <metadata name="Title">Desk tray</metadata>
      <metadata name="Designer">SceneView</metadata>
      <resources>
        <basematerials id="1"><base name="Persimmon" displaycolor="#ED6037"/></basematerials>
        <object id="2" type="model" name="Desk tray" pid="1" pindex="0">
          <mesh><vertices>{vertices}</vertices><triangles>{triangles}</triangles></mesh>
        </object>
      </resources>
      <build><item objectid="2"/></build>
    </model>""",
}
with ZipFile(Path(__file__).with_suffix('.3mf'), 'w') as archive:
    for path, xml in parts.items():
        archive.writestr(ZipInfo(path), xml, compress_type=ZIP_DEFLATED)
