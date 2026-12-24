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
package com.irurueta.geometry.io.internal.threemf;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.GeometryFeature;
import com.irurueta.geometry.io.internal.core.ChunkStaging;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.BaseMaterial;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.ObjectKey;
import com.irurueta.geometry.io.internal.threemf.ThreeMFModel.TextureResource;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.BaseMaterials;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.ColorGroup;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.CompositeMaterials;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.MultiProperties;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.Property;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.Texture;
import com.irurueta.geometry.io.internal.threemf.ThreeMFStagedModel.TextureGroup;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Reads the property resources of the Materials and Properties extension (base materials, color groups, textures,
 * texture coordinates, multiproperties and composite materials), staging the colors, the texture coordinates and the
 * entries of multiproperties. Only the data that does not grow with the mesh stays in the heap: the base materials, the
 * textures and the positions of the staged data. Used by {@link ThreeMFModelReader}.
 */
final class ThreeMFPropertyReader {

    /**
     * Number of entries of multiproperties read at once when a triangle needs one of them.
     */
    static final int MULTI_WINDOW = 1024;

    /**
     * Number of digits of a color without alpha.
     */
    private static final int COLOR_DIGITS = 6;

    /**
     * Number of digits of a color with alpha.
     */
    private static final int COLOR_DIGITS_WITH_ALPHA = 8;

    /**
     * Number of digits of a color component.
     */
    private static final int COMPONENT_DIGITS = 2;

    /**
     * Radix of the colors.
     */
    private static final int HEXADECIMAL = 16;

    /**
     * Alpha of an opaque color.
     */
    private static final int OPAQUE = 0xFF;

    /**
     * Index of the red component in a parsed color.
     */
    private static final int RED = 0;

    /**
     * Index of the green component in a parsed color.
     */
    private static final int GREEN = 1;

    /**
     * Index of the blue component in a parsed color.
     */
    private static final int BLUE = 2;

    /**
     * Index of the alpha component in a parsed color.
     */
    private static final int ALPHA = 3;

    /**
     * End of the messages about a missing resource.
     */
    private static final String DOES_NOT_EXIST = " does not exist";

    /**
     * Start of the messages about an invalid color.
     */
    private static final String INVALID_COLOR = "Invalid color ";

    /**
     * Prefix of the colors.
     */
    private static final String HASH = "#";

    /**
     * Part of a message.
     */
    private static final String RESOURCE = "resource ";

    /**
     * Resources by key, of all the parts.
     */
    private final Map<ObjectKey, Property> properties = new HashMap<>();

    /**
     * Windows of the entries of multiproperties read to resolve triangles.
     */
    private final Map<ChunkStaging, Window> windows = new IdentityHashMap<>();

    /**
     * Staging of the colors.
     */
    private final ChunkStaging colors;

    /**
     * Staging of the texture coordinates.
     */
    private final ChunkStaging textureCoordinates;

    /**
     * Package, to check that the images exist.
     */
    private final ThreeMFPackage pkg;

    /**
     * Features whose data is ignored.
     */
    private final Set<GeometryFeature> repairedFeatures;

    /**
     * Constructor.
     *
     * @param pkg                package.
     * @param colors             staging of the colors, which must have been started.
     * @param textureCoordinates staging of the texture coordinates, which must have been started.
     * @param repairedFeatures   set where the features whose data is ignored are added.
     */
    ThreeMFPropertyReader(final ThreeMFPackage pkg, final ChunkStaging colors, final ChunkStaging textureCoordinates,
                          final Set<GeometryFeature> repairedFeatures) {
        this.pkg = pkg;
        this.colors = colors;
        this.textureCoordinates = textureCoordinates;
        this.repairedFeatures = repairedFeatures;
    }

    /**
     * Gets the resources read so far.
     *
     * @return resources of all the parts, by key. The map is live.
     */
    Map<ObjectKey, Property> getProperties() {
        return properties;
    }

    /**
     * Reads the current element if it is a property resource.
     *
     * @param xml cursor, at the start of a child of {@code resources}.
     * @return true if it was a resource, which has been consumed, or false if it is not one (and has not been
     * consumed).
     * @throws IOException           if the staged data cannot be written.
     * @throws GeometryDataException if the resource is invalid.
     */
    boolean parse(final ThreeMFXml xml) throws IOException, GeometryDataException {
        if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_BASE_MATERIALS)
                || xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_BASE_MATERIALS)) {
            parseBaseMaterials(xml);
        } else if (xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_COLOR_GROUP)) {
            parseColorGroup(xml);
        } else if (xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_TEXTURE_2D)) {
            parseTexture(xml);
        } else if (xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_TEXTURE_2D_GROUP)) {
            parseTextureGroup(xml);
        } else if (xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_MULTI_PROPERTIES)) {
            parseMultiProperties(xml);
        } else if (xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_COMPOSITE_MATERIALS)) {
            parseComposite(xml);
        } else {
            return false;
        }
        return true;
    }

    /**
     * Gets the index of the base material of an entry of multiproperties.
     *
     * @param multi multiproperties.
     * @param index index of the entry, which must be valid.
     * @return index of the base material, or {@link ThreeMFModel#NO_PROPERTY}.
     * @throws IOException           if the staged entries cannot be read.
     * @throws GeometryDataException if the staged entries are truncated.
     */
    int getBaseIndex(final MultiProperties multi, final int index) throws IOException, GeometryDataException {
        final var key = multi.baseMaterials();
        if (key == null) {
            return ThreeMFModel.NO_PROPERTY;
        }
        var window = windows.get(multi.staging());
        if (window == null || index < window.start || index >= window.start + window.count) {
            final var start = index / MULTI_WINDOW * MULTI_WINDOW;
            final var count = (int) Math.min(MULTI_WINDOW, multi.count() - start);
            multi.staging().openFileAccess();
            final var values = multi.staging().readInts((long) start * ThreeMFStagedModel.MULTI_BYTES,
                    Integer.BYTES, count * ThreeMFStagedModel.MULTI_INTS);
            window = new Window(start, count, values);
            windows.put(multi.staging(), window);
        }
        return window.values[(index - window.start) * ThreeMFStagedModel.MULTI_INTS];
    }

    /**
     * Reads a group of base materials.
     *
     * @param xml cursor, at the start of the element.
     * @throws GeometryDataException if it is invalid.
     */
    private void parseBaseMaterials(final ThreeMFXml xml) throws GeometryDataException {
        final var key = register(xml);
        final var materials = new ArrayList<BaseMaterial>();
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_BASE)
                    || xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_BASE)) {
                final var name = xml.attribute(ThreeMFFormat.ATTR_NAME);
                final var color = parseColor(xml, xml.required(ThreeMFFormat.ATTR_DISPLAY_COLOR));
                materials.add(new BaseMaterial(orDefault(name, ""), color[RED], color[GREEN], color[BLUE],
                        color[ALPHA]));
            }
            xml.skip();
        }
        properties.put(key, new BaseMaterials(materials));
    }

    /**
     * Reads a group of colors.
     *
     * @param xml cursor, at the start of the element.
     * @throws IOException           if the colors cannot be staged.
     * @throws GeometryDataException if it is invalid.
     */
    private void parseColorGroup(final ThreeMFXml xml) throws IOException, GeometryDataException {
        final var key = register(xml);
        final var position = colors.position();
        var count = 0L;
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_COLOR)) {
                final var color = parseColor(xml, xml.required(ThreeMFFormat.ATTR_COLOR));
                for (final var component : color) {
                    colors.putByte(component);
                }
                count++;
            }
            xml.skip();
        }
        properties.put(key, new ColorGroup(count, position));
    }

    /**
     * Reads an image.
     *
     * @param xml cursor, at the start of the element.
     * @throws GeometryDataException if it is invalid or the image is not in the package.
     */
    private void parseTexture(final ThreeMFXml xml) throws GeometryDataException {
        final var key = register(xml);
        final var path = pkg.resolve(xml.getEntryName(), xml.required(ThreeMFFormat.ATTR_PATH));
        if (!pkg.hasPart(path)) {
            throw xml.fail("Missing image part " + path);
        }
        final var resource = new TextureResource(path, xml.required(ThreeMFFormat.ATTR_CONTENT_TYPE),
                orDefault(xml.attribute(ThreeMFFormat.ATTR_TILE_STYLE_U), ThreeMFFormat.TILE_WRAP),
                orDefault(xml.attribute(ThreeMFFormat.ATTR_TILE_STYLE_V), ThreeMFFormat.TILE_WRAP),
                orDefault(xml.attribute(ThreeMFFormat.ATTR_FILTER), ThreeMFFormat.FILTER_AUTO));
        xml.skip();
        properties.put(key, new Texture(resource));
    }

    /**
     * Reads a group of texture coordinates.
     *
     * @param xml cursor, at the start of the element.
     * @throws IOException           if the coordinates cannot be staged.
     * @throws GeometryDataException if it is invalid.
     */
    private void parseTextureGroup(final ThreeMFXml xml) throws IOException, GeometryDataException {
        final var key = register(xml);
        final var textureKey = new ObjectKey(xml.getPartKey(), xml.requiredId(ThreeMFFormat.ATTR_TEX_ID));
        if (!(properties.get(textureKey) instanceof Texture)) {
            throw xml.fail("The texture " + textureKey.id() + DOES_NOT_EXIST);
        }
        final var position = textureCoordinates.position();
        var count = 0L;
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_TEX_2_COORD)) {
                textureCoordinates.putFloat(xml.requiredFloat(ThreeMFFormat.ATTR_U));
                textureCoordinates.putFloat(xml.requiredFloat(ThreeMFFormat.ATTR_V));
                count++;
            }
            xml.skip();
        }
        properties.put(key, new TextureGroup(textureKey, count, position));
    }

    /**
     * Reads composite materials, which are read as the first of their base materials.
     *
     * @param xml cursor, at the start of the element.
     * @throws GeometryDataException if it is invalid.
     */
    private void parseComposite(final ThreeMFXml xml) throws GeometryDataException {
        final var key = register(xml);
        final var baseKey = new ObjectKey(xml.getPartKey(), xml.requiredId(ThreeMFFormat.ATTR_MATID));
        final var indices = xml.intList(ThreeMFFormat.ATTR_MATINDICES);
        if (!(properties.get(baseKey) instanceof BaseMaterials base)) {
            throw xml.fail("The base materials " + baseKey.id() + " do not exist");
        }
        if (indices.length == 0 || indices[0] < 0 || indices[0] >= base.materials().size()) {
            throw xml.fail("The first index of the base materials is out of range");
        }
        var count = 0L;
        while (xml.nextChild()) {
            if (xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_COMPOSITE)) {
                count++;
            }
            xml.skip();
        }
        properties.put(key, new CompositeMaterials(baseKey, indices[0], count));
    }

    /**
     * Reads multiproperties, staging one entry (base material, texture coordinates and color) for each of them.
     *
     * @param xml cursor, at the start of the element.
     * @throws IOException           if the entries cannot be staged.
     * @throws GeometryDataException if it is invalid.
     */
    private void parseMultiProperties(final ThreeMFXml xml) throws IOException, GeometryDataException {
        final var key = register(xml);
        final var layers = readLayers(xml);
        final var staging = new ChunkStaging();
        try {
            staging.begin();
            var count = 0L;
            while (xml.nextChild()) {
                // The 3MF Consortium samples (multiprop-*.3mf) write the entries in the core namespace instead of that
                // of the materials extension, so both are accepted.
                if (xml.is(ThreeMFFormat.NS_MATERIALS, ThreeMFFormat.ELEMENT_MULTI)
                        || xml.is(ThreeMFFormat.NS_CORE, ThreeMFFormat.ELEMENT_MULTI)) {
                    layers.stage(xml, staging);
                    count++;
                }
                xml.skip();
            }
            staging.end();
            properties.put(key, new MultiProperties(layers.baseKey(), layers.textureKey(), layers.colorKey(), count,
                    staging));
        } catch (final IOException | GeometryDataException | RuntimeException e) {
            staging.close();
            throw e;
        }
    }

    /**
     * Reads the layers of multiproperties and decides which are used.
     *
     * @param xml cursor, at the start of the element.
     * @return layers.
     * @throws GeometryDataException if a layer is not a property group.
     */
    private Layers readLayers(final ThreeMFXml xml) throws GeometryDataException {
        final var pids = xml.intList(ThreeMFFormat.ATTR_PIDS);
        if (pids.length == 0) {
            throw xml.fail("The multiproperties have no layers");
        }
        final var layers = new Layers(pids.length);
        for (var i = 0; i < pids.length; i++) {
            final var layerKey = new ObjectKey(xml.getPartKey(), pids[i]);
            final var property = properties.get(layerKey);
            if (property == null) {
                throw xml.fail("The layer " + pids[i] + DOES_NOT_EXIST);
            }
            switch (property) {
                case BaseMaterials base -> {
                    if (layers.baseLayer < 0) {
                        layers.baseLayer = i;
                        layers.baseKey = layerKey;
                        layers.baseSize = base.materials().size();
                    } else {
                        repairedFeatures.add(GeometryFeature.MATERIALS);
                    }
                }
                case CompositeMaterials composite -> {
                    if (layers.baseLayer < 0) {
                        layers.baseLayer = i;
                        layers.baseKey = composite.baseMaterials();
                        layers.baseSize = composite.count();
                        layers.fixedBase = composite.baseIndex();
                    } else {
                        repairedFeatures.add(GeometryFeature.MATERIALS);
                    }
                }
                case ColorGroup group -> {
                    if (layers.colorLayer < 0) {
                        layers.colorLayer = i;
                        layers.colorKey = layerKey;
                        layers.colorSize = group.count();
                    } else {
                        repairedFeatures.add(GeometryFeature.VERTEX_COLORS);
                    }
                }
                case TextureGroup group -> {
                    if (layers.textureLayer < 0) {
                        layers.textureLayer = i;
                        layers.textureKey = layerKey;
                        layers.textureSize = group.count();
                    } else {
                        repairedFeatures.add(GeometryFeature.TEXTURES);
                    }
                }
                default -> throw xml.fail(RESOURCE + pids[i] + " is not a property group");
            }
        }
        return layers;
    }

    /**
     * Reads the identifier of the current resource, which must be unique.
     *
     * @param xml cursor, at the start of the element.
     * @return key of the resource.
     * @throws GeometryDataException if the identifier is missing, invalid or repeated.
     */
    private static ObjectKey register(final ThreeMFXml xml) throws GeometryDataException {
        final var id = xml.requiredId(ThreeMFFormat.ATTR_ID);
        xml.registerId(id);
        return new ObjectKey(xml.getPartKey(), id);
    }

    /**
     * Parses a color.
     *
     * @param xml  cursor, for the errors.
     * @param text text with the form {@code #RRGGBB} or {@code #RRGGBBAA}.
     * @return red, green, blue and alpha, between 0 and 255.
     * @throws GeometryDataException if the text is not a color.
     */
    private static int[] parseColor(final ThreeMFXml xml, final String text) throws GeometryDataException {
        final var value = text.strip();
        final var digits = value.startsWith(HASH) ? value.substring(1) : value;
        if (digits.length() != COLOR_DIGITS && digits.length() != COLOR_DIGITS_WITH_ALPHA) {
            throw xml.fail(INVALID_COLOR + text);
        }
        final var result = new int[]{0, 0, 0, OPAQUE};
        try {
            for (var i = 0; i < digits.length() / COMPONENT_DIGITS; i++) {
                result[i] = Integer.parseInt(digits.substring(i * COMPONENT_DIGITS, (i + 1) * COMPONENT_DIGITS),
                        HEXADECIMAL);
            }
        } catch (final NumberFormatException e) {
            throw xml.fail(INVALID_COLOR + text, e);
        }
        return result;
    }

    /**
     * Gets a value or a default.
     *
     * @param value        value, which can be null.
     * @param defaultValue value to be used instead of null.
     * @return value or default.
     */
    private static String orDefault(final String value, final String defaultValue) {
        return value != null ? value : defaultValue;
    }

    /**
     * Entries of multiproperties already read.
     */
    private static final class Window {

        /**
         * Index of the first entry.
         */
        private final int start;

        /**
         * Number of entries.
         */
        private final int count;

        /**
         * Values of the entries.
         */
        private final int[] values;

        /**
         * Constructor.
         *
         * @param start  index of the first entry.
         * @param count  number of entries.
         * @param values values of the entries.
         */
        Window(final int start, final int count, final int[] values) {
            this.start = start;
            this.count = count;
            this.values = values;
        }
    }

    /**
     * Layers of multiproperties and the first one of each kind.
     */
    private static final class Layers {

        /**
         * Number of layers of each entry.
         */
        private final int size;

        /**
         * Index of the layer of base materials, or -1.
         */
        private int baseLayer = -1;

        /**
         * Index of the layer of colors, or -1.
         */
        private int colorLayer = -1;

        /**
         * Index of the layer of texture coordinates, or -1.
         */
        private int textureLayer = -1;

        /**
         * Key of the base materials.
         */
        private ObjectKey baseKey;

        /**
         * Key of the colors.
         */
        private ObjectKey colorKey;

        /**
         * Key of the texture coordinates.
         */
        private ObjectKey textureKey;

        /**
         * Number of base materials, or of composites.
         */
        private long baseSize;

        /**
         * Number of colors.
         */
        private long colorSize;

        /**
         * Number of texture coordinates.
         */
        private long textureSize;

        /**
         * Index of the base material when the layer is a composite, or -1.
         */
        private int fixedBase = -1;

        /**
         * Constructor.
         *
         * @param size number of layers.
         */
        Layers(final int size) {
            this.size = size;
        }

        /**
         * Gets the key of the base materials.
         *
         * @return key, or null.
         */
        ObjectKey baseKey() {
            return baseKey;
        }

        /**
         * Gets the key of the colors.
         *
         * @return key, or null.
         */
        ObjectKey colorKey() {
            return colorKey;
        }

        /**
         * Gets the key of the texture coordinates.
         *
         * @return key, or null.
         */
        ObjectKey textureKey() {
            return textureKey;
        }

        /**
         * Reads an entry and stages its base material, texture coordinates and color.
         *
         * @param xml     cursor, at the start of the entry.
         * @param staging staging of the entries.
         * @throws IOException           if the entry cannot be staged.
         * @throws GeometryDataException if the entry is invalid.
         */
        void stage(final ThreeMFXml xml, final ChunkStaging staging) throws IOException, GeometryDataException {
            // as the specification requires, missing indices are zero and extra ones are ignored
            final var indices = Arrays.copyOf(xml.intList(ThreeMFFormat.ATTR_PINDICES), size);
            final var checkedBase = baseLayer < 0 ? ThreeMFModel.NO_PROPERTY
                    : check(xml, indices[baseLayer], baseSize);
            final var base = fixedBase >= 0 ? fixedBase : checkedBase;
            final var texture = textureLayer < 0 ? ThreeMFModel.NO_PROPERTY
                    : check(xml, indices[textureLayer], textureSize);
            final var color = colorLayer < 0 ? ThreeMFModel.NO_PROPERTY : check(xml, indices[colorLayer], colorSize);
            staging.putInt(base);
            staging.putInt(texture);
            staging.putInt(color);
        }

        /**
         * Checks an index.
         *
         * @param xml   cursor, for the errors.
         * @param index index.
         * @param count number of elements.
         * @return the index.
         * @throws GeometryDataException if the index is out of range.
         */
        private static int check(final ThreeMFXml xml, final int index, final long count) throws GeometryDataException {
            if (index < 0 || index >= count) {
                throw xml.fail("Property index " + index + " is out of range");
            }
            return index;
        }
    }
}
