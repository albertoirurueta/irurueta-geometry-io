# 3DS test samples

Source: https://github.com/assimp/assimp, folder `test/models/3DS/`, commit `60757a1050276267787cf82688816a972284c322`
(files named as the original with the prefix `assimp-`). Nothing from `test/models-nonbsd` is used. The images that the
samples refer to are NOT committed (the Assimp `textures.txt` only says they come from cgtextures.com and are free for
commercial use, which does not clearly allow redistribution).

## MeshLab reference counts

The counts below are those that MeshLab reports after loading each file: `pymeshlab` 2025.7.post1 (PyPI) on Python 3.12,
`MeshSet.load_new_mesh`, adding the faces and vertices of every mesh. They are the reference of acceptance criterion 1 of
issue 52.

| File | Objects | Triangles | Vertices | Texture file names (`MAT_MAPNAME`) | Tool |
|---|---|---|---|---|---|
| `assimp-cube_with_diffuse_texture.3DS` | 1 | 12 | 32 | `TEST.PNG` | MeshLab (`pymeshlab` 2025.7.post1) |
| `assimp-cube_with_specular_texture.3DS` | 1 | 12 | 32 | none | MeshLab (`pymeshlab` 2025.7.post1) |
| `assimp-cubes_with_alpha.3DS` | 5 | 60 | 130 | `BERETTA_.JPG` | MeshLab (`pymeshlab` 2025.7.post1) |
| `assimp-RotatingCube.3DS` | 1 | 12 | 26 | none | MeshLab (`pymeshlab` 2025.7.post1) |
| `assimp-test1.3ds` | 9 | 108 | 288 | `IMAGE1.JPG`, `CWALL02.JPG`, `IMAGE2.JPG` | MeshLab (`pymeshlab` 2025.7.post1) |

## Licence of the samples (Assimp, BSD 3-Clause)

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
    
