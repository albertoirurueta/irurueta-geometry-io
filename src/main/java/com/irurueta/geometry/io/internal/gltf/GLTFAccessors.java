/*
 * Copyright (C) 2012 Alberto Irurueta Carro (alberto@irurueta.com)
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
package com.irurueta.geometry.io.internal.gltf;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;

/**
 * Opens the accessors of a glTF document as {@link GLTFAccessorReader} instances, resolving their buffer views, their
 * sparse substitutions and the data of their buffers. It is shared by the readers of the parts of a document.
 * <p>
 * Instances are not thread safe.
 */
final class GLTFAccessors {

    /**
     * Start of the messages about an accessor.
     */
    private static final String ACCESSOR = "The accessor ";

    /**
     * Document that describes the accessors.
     */
    private final GLTFDocument document;

    /**
     * Source of the data of the buffers.
     */
    private final GLTFBuffers buffers;

    /**
     * Constructor.
     *
     * @param document document that describes the accessors.
     * @param buffers  source of the data of the buffers.
     */
    GLTFAccessors(final GLTFDocument document, final GLTFBuffers buffers) {
        this.document = document;
        this.buffers = buffers;
    }

    /**
     * Opens an optional accessor.
     *
     * @param index         index of the accessor, or null.
     * @param expectedType  type that the accessor must have.
     * @param expectedCount number of elements that the accessor must have.
     * @return reader, or null if there is no accessor.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the accessor is not valid.
     */
    GLTFAccessorReader openOptional(final Integer index, final String expectedType,
                                    final long expectedCount) throws IOException, GeometryDataException {
        return index == null ? null : open(index, expectedType, expectedCount);
    }

    /**
     * Opens an accessor, checking its type and number of elements.
     *
     * @param index         index of the accessor.
     * @param expectedType  type that the accessor must have.
     * @param expectedCount number of elements that the accessor must have.
     * @return reader of the accessor.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the accessor is not valid.
     */
    GLTFAccessorReader open(final int index, final String expectedType, final long expectedCount)
            throws IOException, GeometryDataException {
        final var accessor = document.getAccessors().get(index);
        if (!expectedType.equals(accessor.type())) {
            throw new GeometryDataException(ACCESSOR + index + " has type " + accessor.type() + " instead of "
                    + expectedType);
        }
        if (accessor.count() != expectedCount) {
            throw new GeometryDataException(ACCESSOR + index + " has " + accessor.count()
                    + " elements instead of " + expectedCount);
        }

        GLTFAccessorReader.Sparse sparse = null;
        GLTFBuffers.Source main = null;
        GLTFAccessorReader.View view = null;
        if (accessor.bufferView() >= 0) {
            final var bufferView = document.getBufferViews().get(accessor.bufferView());
            main = buffers.buffer(bufferView.buffer());
            view = view(main, bufferView, accessor.byteOffset(), bufferView.byteStride());
        }
        var fileAccess = main == null ? null : main.fileAccess();
        if (accessor.sparse() != null) {
            final var source = accessor.sparse();
            final var indicesView = document.getBufferViews().get(source.indicesBufferView());
            final var valuesView = document.getBufferViews().get(source.valuesBufferView());
            final var indicesSource = buffers.buffer(indicesView.buffer());
            final var valuesSource = buffers.buffer(valuesView.buffer());
            if (indicesSource.fileAccess() != valuesSource.fileAccess()
                    || fileAccess != null && fileAccess != indicesSource.fileAccess()) {
                throw new GeometryDataException("The data of a sparse accessor must be in the same file as the "
                        + "accessor");
            }
            fileAccess = indicesSource.fileAccess();
            sparse = new GLTFAccessorReader.Sparse(source.count(),
                    view(indicesSource, indicesView, source.indicesByteOffset(), 0), source.indicesComponentType(),
                    view(valuesSource, valuesView, source.valuesByteOffset(), 0));
        }
        if (fileAccess == null) {
            fileAccess = document.getFileAccess();
        }
        return new GLTFAccessorReader(fileAccess, accessor.count(), accessor.componentType(), accessor.type(),
                accessor.normalized(), view, sparse);
    }

    /**
     * Describes the region of a buffer that holds the data of an accessor.
     *
     * @param source     source of the buffer.
     * @param bufferView buffer view.
     * @param byteOffset offset in the buffer view.
     * @param byteStride stride of the elements, or 0.
     * @return view for the accessor reader.
     */
    private static GLTFAccessorReader.View view(final GLTFBuffers.Source source, final GLTFDocument.BufferView
            bufferView, final long byteOffset, final int byteStride) {
        return new GLTFAccessorReader.View(source.start(), source.length(), bufferView.byteOffset(),
                bufferView.byteLength(), byteOffset, byteStride);
    }
}
