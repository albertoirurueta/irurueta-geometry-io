# Scientific and legacy format samples (issue 53)

Reference counts come from the readers below (Python 3.13, virtual environment in the scratchpad): `pymeshlab` 2025.7.post1
(MeshLab), `vtk` 9.7.3, `ezdxf` 1.4.5, `spz` 1.1.0 (the Python binding of nianticlabs/spz, built from commit
`467602e5fb483717f1b83a7cc3b63a11d1f1b6ab`; the `spz` package of PyPI is an unrelated Rust port and was not used), plus
`trimesh` 5.2.5, `meshio` 5.3.5 and `plyfile` 1.1.5 installed for the later checks. Counts are of the file as stored (no change of units
or axes). Images that a sample refers to are NOT committed. Nothing comes from `test/models-nonbsd`.

## Origin of each sample

| File | Origin | Licence |
|---|---|---|
| `assimp-Cube.off`, `assimp-cube_triangulate.dae`, `assimp-kwxport_test_vcolors.dae`, `assimp-lineTest.dxf`, `assimp-PinkEggFromLW.dxf`, `assimp-IndexedLineSet.x3d` | https://github.com/assimp/assimp, folders `test/models/OFF`, `Collada`, `DXF`, `X3D`, commit `60757a1050276267787cf82688816a972284c322`, unchanged | Assimp BSD 3-Clause (below). The COLLADA folder carries `licence.md` (SCEA Shared Source License 1.0): `assimp-cube_triangulate.dae` has its notice inside its `<copyright>` element, and the licence allows redistribution in source form with a copy of the licence and the notice. |
| `vtk-sphere-*.vtk`, `vtk-sphere-*.vtp` | Generated with `vtk` 9.7.3 (`vtkSphereSource`, theta 8, phi 6, point data `RGB` (unsigned char, 3), `Normals` and `height`) in the legacy ASCII and binary writers and in the XML writer: ASCII, appended raw with zlib (`vtk-sphere-appended-raw`), appended raw uncompressed, appended base64 with zlib. The files of PyVista (`globe.vtk`, MIT) were checked and not used: no `.vtp` exists there. Script: `gen_vtk.py` of the scratchpad. | Generated data, no third-party content (VTK is BSD 3-Clause) |
| `vtk-strings-binary.vtk` | Generated with `vtk` 9.7.3 (`vtkPolyDataWriter`, binary): one triangle, string arrays in the field data (`title`, two strings of 11 and 100 characters) and in the point data (`labels`, with an empty string and a non-ASCII one), between the numeric arrays `height` (float, 3) and `after` (double, 3). It shows that binary strings start with their length (1 byte up to 63, 2 bytes up to 16383, 4 bytes and 8 bytes) and are not null terminated. Script: `gen_strings_sample.py` of the scratchpad. | Generated data, no third-party content (VTK is BSD 3-Clause) |
| `spz-hornedlizard-150.spz`, `spz-racoonfamily-150.spz` | 150 splats (evenly spaced indices) of `samples/hornedlizard.spz` and `samples/racoonfamily.spz` of https://github.com/nianticlabs/spz, commit `467602e5fb483717f1b83a7cc3b63a11d1f1b6ab`, re-packed byte by byte (SPZ version 2, degree 3, fractional bits 12; the second one has the antialiased flag) | MIT (below) |
| `spz-hornedlizard-150.splat`, `spz-hornedlizard-150.ply` | The same 150 splats of `hornedlizard`, in the axes RDF, written by the `spz` binding (`save_splat_to_ply`: 3DGS PLY, 62 properties) and by the layout of antimatter15/splat `convert.py` (`.splat`; script `gen_splats.py`) | MIT (derived from the SPZ sample) |
| `authored-cube.off`, `authored-cube.wrl`, `authored-cube.x3d` | Written for these tests: a cube of side 2 with a colour per vertex; the VRML and X3D files have a `DEF` / `USE` and a `Transform` (two cubes) | Same as the project |

The `HelloWorld.wrl` and `HelloX3dTrademark.x3d` of Assimp (Web3D examples, licence by reference only) are not committed, and `Wuson.wrl`
and `Wuson.off` are over 50 KB.

## Reference counts

| File | Vertices | Triangles | Bounding box (min .. max) | Other | Tool |
|---|---|---|---|---|---|
| `assimp-Cube.off` | 8 | 12 (6 quads) | -0.5 .. 0.5 | | MeshLab |
| `authored-cube.off` | 8 | 12 (6 quads) | -1 .. 1 | COFF, vertex colours | MeshLab |
| `assimp-cube_triangulate.dae` | 8 | 12 | -50 .. 50 (cm) | 1 mesh | MeshLab |
| `assimp-kwxport_test_vcolors.dae` | 8 | 12 | -19.685 .. 19.685 (inch) | textures `top.tga`, `bottom.tga`, `updown.tga` | MeshLab |
| `assimp-lineTest.dxf` | 6 (unique) | 3 | -0.5 .. 0.5 | 2 `3DFACE` (a quad and a triangle) and 1 `LINE` | ezdxf |
| `assimp-PinkEggFromLW.dxf` | 266 (unique) | 576 | (-2.15, -2.1, -2.5) .. (2.15, 2.1, 2.6) | 288 `3DFACE` quads | ezdxf |
| `authored-cube.wrl` | 16 | 24 | (-1, -1, -1) .. (5, 1, 1) | 2 instances, transform applied | MeshLab |
| `authored-cube.x3d` | 16 | 24 | (-1, -1, -1) .. (5, 1, 1) | the same scene | MeshLab |
| `assimp-IndexedLineSet.x3d` | 4 | 0 | (0, 0, 0) .. (1, 1, 0) | 1 `IndexedLineSet`, 4 segments, DOCTYPE (read by hand: MeshLab has no lines) | by hand |
| `vtk-sphere-*.vtk`, `vtk-sphere-*.vtp` (6 files) | 34 | 64 | (-0.4755, -0.4755, -0.5) .. (0.4755, 0.4755, 0.5) | 64 polygons, arrays `RGB` (3), `Normals` (3), `height` (1) | vtk 9.7.3 |
| `vtk-strings-binary.vtk` | 3 | 1 | (0, 0, 0) .. (1, 1, 0) | arrays `height` (1) and `after` (1) read; the string arrays are skipped | vtk 9.7.3 |
| `spz-hornedlizard-150.spz` | 150 splats | 0 | x -163.582 .. 128.640; y -148.786 .. 170.979; z -103.528 .. 196.621 (RUB, as stored) | version 2, degree 3, not antialiased | spz 1.1.0 |
| `spz-racoonfamily-150.spz` | 150 splats | 0 | x -191.789 .. 46.669; y -1.109 .. 204.156; z -208.715 .. 117.749 (RUB) | version 2, degree 3, antialiased | spz 1.1.0 |
| `spz-hornedlizard-150.splat` | 150 splats | 0 | x -163.582 .. 128.640; y -170.979 .. 148.786; z -196.621 .. 103.528 (RDF) | 4800 bytes | numpy |
| `spz-hornedlizard-150.ply` | 150 | 0 | the same as `.splat` | 3DGS PLY | MeshLab |

DXF vertex counts are of distinct coordinates; the reader may return more vertices (one for each corner of a `3DFACE`, joined only
for consecutive faces), so tests compare triangles and the bounding box. The cube of the OFF and VRML samples has 6 quads, which a
reader returns as 12 triangles.

## Licence of the Assimp samples (BSD 3-Clause)

    Open Asset Import Library (assimp)
    
    Copyright (c) 2006-2026, assimp team
    All rights reserved.
    
    Redistribution and use of this software in source and binary forms,
    with or without modification, are permitted provided that the
    following conditions are met:
    
    * Redistributions of source code must retain the above
      copyright notice, this list of conditions and the
      following disclaimer.
    
    * Redistributions in binary form must reproduce the above
      copyright notice, this list of conditions and the
      following disclaimer in the documentation and/or other
      materials provided with the distribution.
    
    * Neither the name of the assimp team, nor the names of its
      contributors may be used to endorse or promote products
      derived from this software without specific prior
      written permission of the assimp team.
    
    THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
    "AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
    LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
    A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
    OWNER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
    SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
    LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
    DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
    THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
    (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
    OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.

## Licence of the SPZ samples (MIT)

    MIT License
    
    Copyright (c) 2024 Niantic Labs
    
    Permission is hereby granted, free of charge, to any person obtaining a copy
    of this software and associated documentation files (the "Software"), to deal
    in the Software without restriction, including without limitation the rights
    to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
    copies of the Software, and to permit persons to whom the Software is
    furnished to do so, subject to the following conditions:
    
    The above copyright notice and this permission notice shall be included in all
    copies or substantial portions of the Software.
    
    THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
    IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
    FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
    AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
    LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
    OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
    SOFTWARE.
