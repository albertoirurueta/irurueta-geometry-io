/*
 * Copyright (C) 2026 Alberto Irurueta Carro (alberto@irurueta.com)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.irurueta.geometry.io;

import com.irurueta.geometry.io.internal.splat.GaussianSplats;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/**
 * Writes Gaussian splats to {@code .splat} files (the format of antimatter15/splat): raw records of 32 bytes in
 * little endian, see {@link SPLATLoader}.
 * <p>
 * Splats are written in the order of the source. Other tools sort them by decreasing size and opacity, which only
 * helps progressive viewers to draw the important ones first, and does not change the splats, so this writer does not
 * sort (a sort would need all the splats in memory). Attributes follow the 3DGS PLY convention (see
 * {@link AbstractSplatWriter}); a source without them, such as a mesh or a point cloud, gives opaque round splats.
 * <p>
 * The format has no spherical harmonics: {@code f_rest_*} attributes are lost and reported. The colour is
 * {@code 0.5 + C0 * f_dc} as a byte, the alpha is the sigmoid of the opacity as a byte, the scales are linear
 * ({@code exp}), and the quaternion is normalised and each component is {@code q * 128 + 128}, clamped to a byte
 * (so a component of 1 is written as 255).
 */
public class SPLATWriter extends AbstractSplatWriter {

    /**
     * Number of splats written in each block.
     */
    private static final int BLOCK_SPLATS = 4096;

    /**
     * Number of coordinates, scales and colour channels of a splat.
     */
    private static final int AXES = 3;

    /**
     * Number of components of a quaternion.
     */
    private static final int QUATERNION = 4;

    /**
     * Constructor to write into a file.
     *
     * @param loader loader to load a 3D file.
     * @param file   file where the splats are written.
     */
    public SPLATWriter(final GeometryLoader loader, final File file) {
        super(loader, file);
    }

    /**
     * Constructor to write into a file.
     *
     * @param loader   loader to load a 3D file.
     * @param file     file where the splats are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public SPLATWriter(final GeometryLoader loader, final File file, final GeometryWriterListener listener) {
        super(loader, file, listener);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader loader to load a 3D file.
     * @param stream stream where the splats are written.
     */
    public SPLATWriter(final GeometryLoader loader, final OutputStream stream) {
        super(loader, stream);
    }

    /**
     * Constructor to write into a stream, which is flushed but not closed.
     *
     * @param loader   loader to load a 3D file.
     * @param stream   stream where the splats are written.
     * @param listener listener to be notified of progress changes or when writing starts or finishes.
     */
    public SPLATWriter(final GeometryLoader loader, final OutputStream stream,
                       final GeometryWriterListener listener) {
        super(loader, stream, listener);
    }

    /**
     * Writes the header: this format has none.
     *
     * @param out     output.
     * @param summary summary of the source.
     */
    @Override
    protected void writeHeader(final OutputStream out, final Summary summary) {
        // no header
    }

    /**
     * Writes the splats of a chunk.
     *
     * @param out     output.
     * @param summary summary of the source.
     * @param chunk   chunk with every attribute of the summary.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    protected void writePoints(final OutputStream out, final Summary summary, final DataChunk chunk)
            throws IOException {
        final var splat = new Splat(summary, getDefaultScale());
        splat.bind(chunk);
        final var total = splat.getCount();
        final var origin = getOrigin();
        final var q = new float[QUATERNION];
        final var buffer = ByteBuffer.allocate(Math.min(total, BLOCK_SPLATS) * SPLATLoader.RECORD_BYTES)
                .order(ByteOrder.LITTLE_ENDIAN);
        for (var start = 0; start < total; start += BLOCK_SPLATS) {
            final var end = Math.min(total, start + BLOCK_SPLATS);
            buffer.clear();
            for (var i = start; i < end; i++) {
                for (var axis = 0; axis < AXES; axis++) {
                    buffer.putFloat((float) (splat.getPosition(i, axis) + origin[axis]));
                }
                for (var axis = 0; axis < AXES; axis++) {
                    buffer.putFloat(GaussianSplats.logToScale(splat.getScale(i, axis)));
                }
                for (var channel = 0; channel < AXES; channel++) {
                    buffer.put((byte) GaussianSplats.dcToSplatColor(splat.getDc(i, channel)));
                }
                buffer.put((byte) GaussianSplats.logitToAlpha(splat.getOpacity(i)));
                for (var c = 0; c < QUATERNION; c++) {
                    q[c] = splat.getRotation(i, c);
                }
                GaussianSplats.normalize(q);
                for (var c = 0; c < QUATERNION; c++) {
                    buffer.put((byte) GaussianSplats.componentToSplatRotation(q[c]));
                }
            }
            out.write(buffer.array(), 0, buffer.position());
        }
    }

    /**
     * Finishes the output.
     *
     * @param out     output.
     * @param summary summary of the source.
     * @throws IOException if an I/O error occurs.
     */
    @Override
    protected void writeEnd(final OutputStream out, final Summary summary) throws IOException {
        out.flush();
    }

    /**
     * Indicates that this format has no harmonics.
     *
     * @return false.
     */
    @Override
    boolean holdsHarmonics() {
        return false;
    }
}
