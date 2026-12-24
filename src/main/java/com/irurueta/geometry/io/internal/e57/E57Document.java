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
package com.irurueta.geometry.io.internal.e57;

import com.irurueta.geometry.io.GeometryDataException;
import com.irurueta.geometry.io.internal.core.XmlReaders;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import javax.xml.stream.XMLOutputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;
import javax.xml.stream.XMLStreamWriter;

/**
 * XML section of an E57 file (ASTM E2807).
 * Only the scans of {@code data3D} are kept: everything else (images, extensions, unknown elements) is skipped.
 * The XML is read with a hardened reader that rejects DTDs and external entities.
 */
public final class E57Document {

    /**
     * Namespace of the E57 elements.
     */
    private static final String NAMESPACE_E57 = "http://www.astm.org/COMMIT/E57/2010-e57-v1.0";

    /**
     * Prefix of the extension of the normals.
     */
    private static final String PREFIX_NORMALS = "nor";

    /**
     * Namespace of the extension of the normals.
     */
    private static final String NAMESPACE_NORMALS = "http://www.libe57.org/E57_NOR_surface_normals.xsd";

    /**
     * Name of the root element.
     */
    private static final String ROOT = "e57Root";

    /**
     * Name of the element with the scans.
     */
    private static final String DATA_3D = "data3D";

    /**
     * Name of the element with the images, written empty and read.
     */
    private static final String IMAGES_2D = "images2D";

    /**
     * Name of the element with the guid of the scan associated to an image.
     */
    private static final String ASSOCIATED_GUID = "associatedData3DGuid";

    /**
     * Name of the element with the pinhole representation of an image.
     */
    private static final String PINHOLE_REPRESENTATION = "pinholeRepresentation";

    /**
     * Name of the element with the spherical representation of an image.
     */
    private static final String SPHERICAL_REPRESENTATION = "sphericalRepresentation";

    /**
     * Name of the element with the cylindrical representation of an image.
     */
    private static final String CYLINDRICAL_REPRESENTATION = "cylindricalRepresentation";

    /**
     * Name of the element with the width of an image.
     */
    private static final String IMAGE_WIDTH = "imageWidth";

    /**
     * Name of the element with the height of an image.
     */
    private static final String IMAGE_HEIGHT = "imageHeight";

    /**
     * Name of the element with the focal length of a pinhole image.
     */
    private static final String FOCAL_LENGTH = "focalLength";

    /**
     * Name of the element with the width of a pixel.
     */
    private static final String PIXEL_WIDTH = "pixelWidth";

    /**
     * Name of the element with the height of a pixel.
     */
    private static final String PIXEL_HEIGHT = "pixelHeight";

    /**
     * Name of the element with the horizontal principal point.
     */
    private static final String PRINCIPAL_POINT_X = "principalPointX";

    /**
     * Name of the element with the vertical principal point.
     */
    private static final String PRINCIPAL_POINT_Y = "principalPointY";

    /**
     * Name of the elements of a vector.
     */
    private static final String VECTOR_CHILD = "vectorChild";

    /**
     * Name of the element with the name of a scan.
     */
    private static final String NAME = "name";

    /**
     * Name of the element with a unique identifier.
     */
    private static final String GUID = "guid";

    /**
     * Name of the element with the pose of a scan.
     */
    private static final String POSE = "pose";

    /**
     * Name of the element with the rotation of a pose.
     */
    private static final String ROTATION = "rotation";

    /**
     * Name of the element with the translation of a pose.
     */
    private static final String TRANSLATION = "translation";

    /**
     * Name of the element with the Cartesian bounds.
     */
    private static final String CARTESIAN_BOUNDS = "cartesianBounds";

    /**
     * Name of the element with the colour limits.
     */
    private static final String COLOR_LIMITS = "colorLimits";

    /**
     * Name of the element with the intensity limits.
     */
    private static final String INTENSITY_LIMITS = "intensityLimits";

    /**
     * Name of the element with the points.
     */
    private static final String POINTS = "points";

    /**
     * Name of the element with the prototype of the points.
     */
    private static final String PROTOTYPE = "prototype";

    /**
     * Name of the element with the codecs of the points.
     */
    private static final String CODECS = "codecs";

    /**
     * Name of the attribute with the type of an element.
     */
    private static final String ATTR_TYPE = "type";

    /**
     * Name of the attribute with the physical offset of the binary section.
     */
    private static final String ATTR_FILE_OFFSET = "fileOffset";

    /**
     * Name of the attribute with the number of records.
     */
    private static final String ATTR_RECORD_COUNT = "recordCount";

    /**
     * Name of the attribute with the precision of a float.
     */
    private static final String ATTR_PRECISION = "precision";

    /**
     * Name of the attribute with the minimum of an integer.
     */
    private static final String ATTR_MINIMUM = "minimum";

    /**
     * Name of the attribute with the maximum of an integer.
     */
    private static final String ATTR_MAXIMUM = "maximum";

    /**
     * Name of the attribute with the scale of a scaled integer.
     */
    private static final String ATTR_SCALE = "scale";

    /**
     * Name of the attribute with the offset of a scaled integer.
     */
    private static final String ATTR_OFFSET = "offset";

    /**
     * Type of the elements that hold floats.
     */
    private static final String TYPE_FLOAT = "Float";

    /**
     * Type of the elements that hold integers.
     */
    private static final String TYPE_INTEGER = "Integer";

    /**
     * Type of the elements that hold scaled integers.
     */
    private static final String TYPE_SCALED_INTEGER = "ScaledInteger";

    /**
     * Type of the elements that hold structures.
     */
    private static final String TYPE_STRUCTURE = "Structure";

    /**
     * Type of the elements that hold vectors.
     */
    private static final String TYPE_VECTOR = "Vector";

    /**
     * Type of the elements that hold strings.
     */
    private static final String TYPE_STRING = "String";

    /**
     * Value of the precision of single precision floats.
     */
    private static final String PRECISION_SINGLE = "single";

    /**
     * Value of the precision of double precision floats.
     */
    private static final String PRECISION_DOUBLE = "double";

    /**
     * Name of the x element.
     */
    private static final String NAME_X = "x";

    /**
     * Name of the y element.
     */
    private static final String NAME_Y = "y";

    /**
     * Name of the z element.
     */
    private static final String NAME_Z = "z";

    /**
     * Value of the boolean attributes and of the major version.
     */
    private static final String ONE = "1";

    /**
     * Attribute that allows children of different types in a vector.
     */
    private static final String ATTR_HETEROGENEOUS = "allowHeterogeneousChildren";

    /**
     * Opening brace of a GUID.
     */
    private static final String BRACE_OPEN = "{";

    /**
     * Closing brace of a GUID.
     */
    private static final String BRACE_CLOSE = "}";

    /**
     * Separator of a namespace prefix.
     */
    private static final String PREFIX_SEPARATOR = ":";

    /**
     * Start of the message about a field.
     */
    private static final String FIELD_MESSAGE = "The E57 field ";

    /**
     * Names of the elements of a rotation.
     */
    private static final String[] ROTATION_NAMES = {"w", NAME_X, NAME_Y, NAME_Z};

    /**
     * Names of the elements of a translation.
     */
    private static final String[] TRANSLATION_NAMES = {NAME_X, NAME_Y, NAME_Z};

    /**
     * Names of the elements of the Cartesian bounds.
     */
    private static final String[] BOUNDS_NAMES = {
        "xMinimum", "xMaximum", "yMinimum", "yMaximum", "zMinimum", "zMaximum"
    };

    /**
     * Names of the elements of the colour limits.
     */
    private static final String[] COLOR_NAMES = {
        "colorRedMinimum", "colorRedMaximum", "colorGreenMinimum", "colorGreenMaximum", "colorBlueMinimum",
        "colorBlueMaximum"
    };

    /**
     * Names of the elements of the intensity limits.
     */
    private static final String[] INTENSITY_NAMES = {"intensityMinimum", "intensityMaximum"};

    /**
     * Version of the E57 format written.
     */
    private static final String VERSION_MAJOR = ONE;

    /**
     * Scans of the document.
     */
    private final List<E57Scan> scans;

    /**
     * Images of the document. Only read: {@link #write(OutputStream)} writes an empty {@code images2D}.
     */
    private final List<E57Image> images;

    /**
     * Constructor.
     *
     * @param scans scans of the document.
     */
    public E57Document(final List<E57Scan> scans) {
        this(scans, List.of());
    }

    /**
     * Constructor.
     *
     * @param scans  scans of the document.
     * @param images images of the document.
     */
    E57Document(final List<E57Scan> scans, final List<E57Image> images) {
        this.scans = List.copyOf(scans);
        this.images = List.copyOf(images);
    }

    /**
     * Gets the scans of the document.
     *
     * @return scans.
     */
    public List<E57Scan> getScans() {
        return scans;
    }

    /**
     * Gets the images of the document ({@code images2D}).
     *
     * @return images, empty when the file has none.
     */
    public List<E57Image> getImages() {
        return images;
    }

    /**
     * Reads the XML section of an E57 file, keeping only the scans and the images.
     *
     * @param xml stream with the XML. It is not closed.
     * @return document.
     * @throws GeometryDataException if the XML is malformed, a {@code points} element has no {@code fileOffset},
     *                         {@code recordCount} or {@code prototype}, an integer field has more than 64 bits, or a
     *                         field has another type (e.g. {@code String}).
     */
    public static E57Document read(final InputStream xml) throws GeometryDataException {
        final var result = new ArrayList<E57Scan>();
        final var imageList = new ArrayList<E57Image>();
        try {
            final var reader = XmlReaders.newReader(xml);
            try {
                while (reader.hasNext() && !reader.isStartElement()) {
                    reader.next();
                }
                if (!reader.isStartElement()) {
                    throw new GeometryDataException("The E57 XML has no root element");
                }
                children(reader, name -> {
                    if (DATA_3D.equals(name)) {
                        children(reader, scanName -> result.add(readScan(reader)));
                    } else if (IMAGES_2D.equals(name)) {
                        children(reader, imageName -> imageList.add(readImage(reader)));
                    } else {
                        skip(reader);
                    }
                });
            } finally {
                reader.close();
            }
        } catch (final XMLStreamException e) {
            throw new GeometryDataException("Malformed E57 XML: " + e.getMessage(), e);
        }
        return new E57Document(result, imageList);
    }

    /**
     * Writes the XML section of an E57 file: the root with its scans, their bounds and limits, an empty
     * {@code images2D}, and the declaration of the namespace of the normals when a field is a normal.
     *
     * @param out stream to write to. It is not closed.
     * @throws GeometryDataException if the XML cannot be written.
     */
    public void write(final OutputStream out) throws GeometryDataException {
        try {
            final var writer = XMLOutputFactory.newFactory().createXMLStreamWriter(out, StandardCharsets.UTF_8.name());
            try {
                writer.writeStartDocument(StandardCharsets.UTF_8.name(), "1.0");
                writer.writeStartElement(ROOT);
                writer.writeAttribute(ATTR_TYPE, TYPE_STRUCTURE);
                writer.writeDefaultNamespace(NAMESPACE_E57);
                if (hasNormals()) {
                    writer.writeNamespace(PREFIX_NORMALS, NAMESPACE_NORMALS);
                }
                writeString(writer, "formatName", "ASTM E57 3D Imaging Data File");
                writeString(writer, GUID, BRACE_OPEN + UUID.randomUUID() + BRACE_CLOSE);
                writeInteger(writer, "versionMajor", VERSION_MAJOR);
                writeInteger(writer, "versionMinor", "0");
                writer.writeStartElement(DATA_3D);
                writer.writeAttribute(ATTR_TYPE, TYPE_VECTOR);
                writer.writeAttribute(ATTR_HETEROGENEOUS, ONE);
                for (final var scan : scans) {
                    writeScan(writer, scan);
                }
                writer.writeEndElement();
                writer.writeStartElement(IMAGES_2D);
                writer.writeAttribute(ATTR_TYPE, TYPE_VECTOR);
                writer.writeAttribute(ATTR_HETEROGENEOUS, ONE);
                writer.writeEndElement();
                writer.writeEndElement();
                writer.writeEndDocument();
                writer.flush();
            } finally {
                writer.close();
            }
        } catch (final XMLStreamException e) {
            throw new GeometryDataException("The E57 XML cannot be written: " + e.getMessage(), e);
        }
    }

    /**
     * Indicates whether any field of any scan belongs to the extension of the normals.
     *
     * @return true if there is one.
     */
    private boolean hasNormals() {
        return scans.stream().flatMap(scan -> scan.fields().stream())
                .anyMatch(field -> field.name().startsWith(PREFIX_NORMALS + PREFIX_SEPARATOR));
    }

    /**
     * Writes a scan.
     *
     * @param writer writer.
     * @param scan   scan.
     * @throws XMLStreamException if it cannot be written.
     */
    private static void writeScan(final XMLStreamWriter writer, final E57Scan scan) throws XMLStreamException {
        writer.writeStartElement(VECTOR_CHILD);
        writer.writeAttribute(ATTR_TYPE, TYPE_STRUCTURE);
        if (scan.name() != null) {
            writeString(writer, NAME, scan.name());
        }
        writeString(writer, GUID, scan.guid() != null ? scan.guid() : BRACE_OPEN + UUID.randomUUID() + BRACE_CLOSE);
        if (scan.rotation() != null || scan.translation() != null) {
            writer.writeStartElement(POSE);
            writer.writeAttribute(ATTR_TYPE, TYPE_STRUCTURE);
            writeFloats(writer, ROTATION, ROTATION_NAMES, scan.rotation() != null ? scan.rotation()
                    : new double[]{1.0, 0.0, 0.0, 0.0});
            writeFloats(writer, TRANSLATION, TRANSLATION_NAMES, scan.translation() != null ? scan.translation()
                    : new double[TRANSLATION_NAMES.length]);
            writer.writeEndElement();
        }
        if (scan.bounds() != null) {
            writeFloats(writer, CARTESIAN_BOUNDS, BOUNDS_NAMES, scan.bounds());
        }
        if (scan.colorLimits() != null) {
            writeFloats(writer, COLOR_LIMITS, COLOR_NAMES, scan.colorLimits());
        }
        if (scan.intensityLimits() != null) {
            writeFloats(writer, INTENSITY_LIMITS, INTENSITY_NAMES, scan.intensityLimits());
        }
        writer.writeStartElement(POINTS);
        writer.writeAttribute(ATTR_TYPE, "CompressedVector");
        writer.writeAttribute(ATTR_FILE_OFFSET, Long.toString(scan.fileOffset()));
        writer.writeAttribute(ATTR_RECORD_COUNT, Long.toString(scan.recordCount()));
        writer.writeStartElement(PROTOTYPE);
        writer.writeAttribute(ATTR_TYPE, TYPE_STRUCTURE);
        for (final var field : scan.fields()) {
            writeField(writer, field);
        }
        writer.writeEndElement();
        writer.writeStartElement(CODECS);
        writer.writeAttribute(ATTR_TYPE, TYPE_VECTOR);
        writer.writeAttribute(ATTR_HETEROGENEOUS, ONE);
        writer.writeEndElement();
        writer.writeEndElement();
        writer.writeEndElement();
    }

    /**
     * Writes a field of the prototype.
     *
     * @param writer writer.
     * @param field  field.
     * @throws XMLStreamException if it cannot be written.
     */
    private static void writeField(final XMLStreamWriter writer, final E57Field field) throws XMLStreamException {
        final var prefixLength = PREFIX_NORMALS.length() + 1;
        if (field.name().startsWith(PREFIX_NORMALS + PREFIX_SEPARATOR)) {
            writer.writeStartElement(PREFIX_NORMALS, field.name().substring(prefixLength), NAMESPACE_NORMALS);
        } else {
            writer.writeStartElement(field.name());
        }
        switch (field.kind()) {
            case FLOAT -> {
                writer.writeAttribute(ATTR_TYPE, TYPE_FLOAT);
                writer.writeAttribute(ATTR_PRECISION, field.doublePrecision() ? PRECISION_DOUBLE
                        : PRECISION_SINGLE);
            }
            case INTEGER -> {
                writer.writeAttribute(ATTR_TYPE, TYPE_INTEGER);
                writer.writeAttribute(ATTR_MINIMUM, Long.toString(field.minimum()));
                writer.writeAttribute(ATTR_MAXIMUM, Long.toString(field.maximum()));
            }
            default -> {
                writer.writeAttribute(ATTR_TYPE, TYPE_SCALED_INTEGER);
                writer.writeAttribute(ATTR_MINIMUM, Long.toString(field.minimum()));
                writer.writeAttribute(ATTR_MAXIMUM, Long.toString(field.maximum()));
                writer.writeAttribute(ATTR_SCALE, Double.toString(field.scale()));
                writer.writeAttribute(ATTR_OFFSET, Double.toString(field.offset()));
            }
        }
        writer.writeEndElement();
    }

    /**
     * Writes a structure of floats.
     *
     * @param writer writer.
     * @param name   name of the structure.
     * @param names  names of the floats.
     * @param values values of the floats.
     * @throws XMLStreamException if it cannot be written.
     */
    private static void writeFloats(final XMLStreamWriter writer, final String name, final String[] names,
                                    final double[] values) throws XMLStreamException {
        writer.writeStartElement(name);
        writer.writeAttribute(ATTR_TYPE, TYPE_STRUCTURE);
        for (var i = 0; i < names.length; i++) {
            writer.writeStartElement(names[i]);
            writer.writeAttribute(ATTR_TYPE, TYPE_FLOAT);
            writer.writeAttribute(ATTR_PRECISION, PRECISION_DOUBLE);
            writer.writeCharacters(Double.toString(values[i]));
            writer.writeEndElement();
        }
        writer.writeEndElement();
    }

    /**
     * Writes a string element.
     *
     * @param writer writer.
     * @param name   name of the element.
     * @param value  value.
     * @throws XMLStreamException if it cannot be written.
     */
    private static void writeString(final XMLStreamWriter writer, final String name, final String value)
            throws XMLStreamException {
        writer.writeStartElement(name);
        writer.writeAttribute(ATTR_TYPE, TYPE_STRING);
        writer.writeCharacters(value);
        writer.writeEndElement();
    }

    /**
     * Writes an integer element.
     *
     * @param writer writer.
     * @param name   name of the element.
     * @param value  value.
     * @throws XMLStreamException if it cannot be written.
     */
    private static void writeInteger(final XMLStreamWriter writer, final String name, final String value)
            throws XMLStreamException {
        writer.writeStartElement(name);
        writer.writeAttribute(ATTR_TYPE, TYPE_INTEGER);
        writer.writeCharacters(value);
        writer.writeEndElement();
    }

    /**
     * Reads a scan. The reader is at the start of the element and ends after its end.
     *
     * @param reader reader.
     * @return scan.
     * @throws XMLStreamException    if the XML is malformed.
     * @throws GeometryDataException if the scan is not valid.
     */
    private static E57Scan readScan(final XMLStreamReader reader) throws XMLStreamException, GeometryDataException {
        final var name = new String[1];
        final var guid = new String[1];
        final var pose = new double[2][];
        final var bounds = new double[1][];
        final var color = new double[1][];
        final var intensity = new double[1][];
        final var points = new Points[1];
        children(reader, element -> {
            switch (element) {
                case NAME -> name[0] = reader.getElementText();
                case GUID -> guid[0] = reader.getElementText();
                case POSE -> readPose(reader, pose);
                case CARTESIAN_BOUNDS -> bounds[0] = readFloats(reader, BOUNDS_NAMES);
                case COLOR_LIMITS -> color[0] = readFloats(reader, COLOR_NAMES);
                case INTENSITY_LIMITS -> intensity[0] = readFloats(reader, INTENSITY_NAMES);
                case POINTS -> points[0] = readPoints(reader);
                default -> skip(reader);
            }
        });
        if (points[0] == null) {
            throw new GeometryDataException("An E57 scan has no points element");
        }
        return new E57Scan(name[0], guid[0], pose[0], pose[1], bounds[0], color[0], intensity[0],
                points[0].fileOffset, points[0].recordCount, points[0].fields);
    }

    /**
     * Reads an image. The reader is at the start of the element and ends after its end.
     * Unknown children (such as image blobs) are skipped.
     *
     * @param reader reader.
     * @return image.
     * @throws XMLStreamException    if the XML is malformed.
     * @throws GeometryDataException if a number is not valid.
     */
    private static E57Image readImage(final XMLStreamReader reader) throws XMLStreamException, GeometryDataException {
        final var name = new String[1];
        final var guid = new String[1];
        final var associated = new String[1];
        final var pose = new double[2][];
        final var kind = new E57Image.Kind[1];
        final var values = new LinkedHashMap<String, Double>();
        children(reader, element -> {
            switch (element) {
                case NAME -> name[0] = reader.getElementText();
                case GUID -> guid[0] = reader.getElementText();
                case ASSOCIATED_GUID -> associated[0] = reader.getElementText();
                case POSE -> readPose(reader, pose);
                case PINHOLE_REPRESENTATION -> {
                    kind[0] = E57Image.Kind.PINHOLE;
                    readRepresentation(reader, values);
                }
                case SPHERICAL_REPRESENTATION -> {
                    kind[0] = E57Image.Kind.SPHERICAL;
                    readRepresentation(reader, values);
                }
                case CYLINDRICAL_REPRESENTATION -> {
                    kind[0] = E57Image.Kind.CYLINDRICAL;
                    readRepresentation(reader, values);
                }
                default -> skip(reader);
            }
        });
        return new E57Image(name[0], guid[0], associated[0], pose[0], pose[1], kind[0],
                (int) value(values, IMAGE_WIDTH), (int) value(values, IMAGE_HEIGHT), value(values, FOCAL_LENGTH),
                value(values, PIXEL_WIDTH), value(values, PIXEL_HEIGHT), value(values, PRINCIPAL_POINT_X),
                value(values, PRINCIPAL_POINT_Y), values);
    }

    /**
     * Reads the numeric children of the representation of an image, skipping the others (e.g. image blobs).
     *
     * @param reader reader at the start of the representation. It ends after its end.
     * @param values map that receives the numbers by name.
     * @throws XMLStreamException    if the XML is malformed.
     * @throws GeometryDataException if a number is not valid.
     */
    private static void readRepresentation(final XMLStreamReader reader, final Map<String, Double> values)
            throws XMLStreamException, GeometryDataException {
        children(reader, element -> {
            final var type = reader.getAttributeValue(null, ATTR_TYPE);
            if (TYPE_FLOAT.equals(type) || TYPE_INTEGER.equals(type)) {
                values.put(element, parseDouble(reader.getElementText()));
            } else {
                skip(reader);
            }
        });
    }

    /**
     * Gets a value of a map or 0.
     *
     * @param values map of values.
     * @param name   name of the value.
     * @return value or 0 when it is missing.
     */
    private static double value(final Map<String, Double> values, final String name) {
        return values.getOrDefault(name, 0.0);
    }

    /**
     * Reads a pose. The reader is at the start of the element and ends after its end.
     *
     * @param reader reader.
     * @param pose   array of two elements that receives the rotation and the translation.
     * @throws XMLStreamException    if the XML is malformed.
     * @throws GeometryDataException if a number is not valid.
     */
    private static void readPose(final XMLStreamReader reader, final double[][] pose)
            throws XMLStreamException, GeometryDataException {
        pose[0] = new double[]{1.0, 0.0, 0.0, 0.0};
        pose[1] = new double[TRANSLATION_NAMES.length];
        children(reader, element -> {
            switch (element) {
                case ROTATION -> pose[0] = readFloats(reader, ROTATION_NAMES, pose[0]);
                case TRANSLATION -> pose[1] = readFloats(reader, TRANSLATION_NAMES, pose[1]);
                default -> skip(reader);
            }
        });
    }

    /**
     * Reads a structure of numbers, whose missing values are 0.
     *
     * @param reader reader at the start of the structure. It ends after its end.
     * @param names  names of the numbers.
     * @return values.
     * @throws XMLStreamException    if the XML is malformed.
     * @throws GeometryDataException if a number is not valid.
     */
    private static double[] readFloats(final XMLStreamReader reader, final String[] names)
            throws XMLStreamException, GeometryDataException {
        return readFloats(reader, names, new double[names.length]);
    }

    /**
     * Reads a structure of numbers.
     *
     * @param reader   reader at the start of the structure. It ends after its end.
     * @param names    names of the numbers.
     * @param defaults values of the numbers that the structure does not have. It is not modified.
     * @return values.
     * @throws XMLStreamException    if the XML is malformed.
     * @throws GeometryDataException if a number is not valid.
     */
    private static double[] readFloats(final XMLStreamReader reader, final String[] names, final double[] defaults)
            throws XMLStreamException, GeometryDataException {
        final var result = defaults.clone();
        children(reader, element -> {
            for (var i = 0; i < names.length; i++) {
                if (names[i].equals(element)) {
                    result[i] = parseDouble(reader.getElementText());
                    return;
                }
            }
            skip(reader);
        });
        return result;
    }

    /**
     * Reads the points of a scan. The reader is at the start of the element and ends after its end.
     *
     * @param reader reader.
     * @return points.
     * @throws XMLStreamException    if the XML is malformed.
     * @throws GeometryDataException if the points are not valid.
     */
    private static Points readPoints(final XMLStreamReader reader) throws XMLStreamException, GeometryDataException {
        final var offset = parseLong(reader.getAttributeValue(null, ATTR_FILE_OFFSET), ATTR_FILE_OFFSET);
        final var count = parseLong(reader.getAttributeValue(null, ATTR_RECORD_COUNT), ATTR_RECORD_COUNT);
        final var fields = new ArrayList<E57Field>();
        final var found = new boolean[1];
        children(reader, element -> {
            if (PROTOTYPE.equals(element)) {
                found[0] = true;
                children(reader, field -> fields.add(readField(reader)));
            } else {
                skip(reader);
            }
        });
        if (!found[0]) {
            throw new GeometryDataException("The E57 points element has no prototype");
        }
        return new Points(offset, count, fields);
    }

    /**
     * Reads a field of the prototype. The reader is at the start of the element and ends after its end.
     *
     * @param reader reader.
     * @return field.
     * @throws XMLStreamException    if the XML is malformed.
     * @throws GeometryDataException if the field is not valid.
     */
    private static E57Field readField(final XMLStreamReader reader) throws XMLStreamException, GeometryDataException {
        final var prefix = reader.getPrefix();
        final var name = prefix == null || prefix.isEmpty() ? reader.getLocalName()
                : prefix + PREFIX_SEPARATOR + reader.getLocalName();
        final var type = reader.getAttributeValue(null, ATTR_TYPE);
        final E57Field result;
        if (TYPE_FLOAT.equals(type)) {
            final var precision = reader.getAttributeValue(null, ATTR_PRECISION);
            result = new E57Field(name, E57Field.Kind.FLOAT, !PRECISION_SINGLE.equals(precision), 0L, 0L, 1.0, 0.0);
        } else if (TYPE_INTEGER.equals(type) || TYPE_SCALED_INTEGER.equals(type)) {
            final var scaled = TYPE_SCALED_INTEGER.equals(type);
            final var min = parseBound(reader.getAttributeValue(null, ATTR_MINIMUM), Long.MIN_VALUE, name);
            final var max = parseBound(reader.getAttributeValue(null, ATTR_MAXIMUM), Long.MAX_VALUE, name);
            if (max.compareTo(min) < 0) {
                throw new GeometryDataException(FIELD_MESSAGE + name + " has a maximum below its minimum");
            }
            final var scale = scaled ? parseOptional(reader.getAttributeValue(null, ATTR_SCALE), 1.0) : 1.0;
            final var offset = scaled ? parseOptional(reader.getAttributeValue(null, ATTR_OFFSET), 0.0) : 0.0;
            result = new E57Field(name, scaled ? E57Field.Kind.SCALED_INTEGER : E57Field.Kind.INTEGER, false,
                    min.longValue(), max.longValue(), scale, offset);
        } else {
            throw new GeometryDataException(FIELD_MESSAGE + name + " has an unsupported type: " + type);
        }
        skip(reader);
        return result;
    }

    /**
     * Parses the minimum or maximum of an integer field.
     *
     * @param text         text, or null when the attribute is missing.
     * @param defaultValue value when it is missing.
     * @param name         name of the field.
     * @return value.
     * @throws GeometryDataException if it is not a number or does not fit in 64 bits.
     */
    private static BigInteger parseBound(final String text, final long defaultValue, final String name)
            throws GeometryDataException {
        if (text == null) {
            return BigInteger.valueOf(defaultValue);
        }
        final BigInteger value;
        try {
            value = new BigInteger(text.trim());
        } catch (final NumberFormatException e) {
            throw new GeometryDataException(FIELD_MESSAGE + name + " has an invalid limit: " + text, e);
        }
        if (value.bitLength() >= Long.SIZE) {
            throw new GeometryDataException(FIELD_MESSAGE + name + " has more than 64 bits");
        }
        return value;
    }

    /**
     * Parses a number that may be missing.
     *
     * @param text         text, or null.
     * @param defaultValue value when the text is null.
     * @return value.
     * @throws GeometryDataException if it is not a number.
     */
    private static double parseOptional(final String text, final double defaultValue) throws GeometryDataException {
        return text == null ? defaultValue : parseDouble(text);
    }

    /**
     * Parses a floating point number. An empty element is the default value 0 of the E57 standard, which
     * libE57Format writes for a zero (e.g. {@code <colorRedMinimum type="Integer"/>}).
     *
     * @param text text.
     * @return value.
     * @throws GeometryDataException if it is not a number.
     */
    private static double parseDouble(final String text) throws GeometryDataException {
        if (text.isBlank()) {
            return 0.0;
        }
        try {
            return Double.parseDouble(text.trim());
        } catch (final NumberFormatException e) {
            throw new GeometryDataException("Invalid number in the E57 XML: " + text, e);
        }
    }

    /**
     * Parses a required whole number attribute.
     *
     * @param text text, or null when the attribute is missing.
     * @param name name of the attribute.
     * @return value.
     * @throws GeometryDataException if it is missing or not a number.
     */
    private static long parseLong(final String text, final String name) throws GeometryDataException {
        if (text == null) {
            throw new GeometryDataException("The E57 points element has no " + name);
        }
        try {
            return Long.parseLong(text.trim());
        } catch (final NumberFormatException e) {
            throw new GeometryDataException("The E57 points element has an invalid " + name + ": " + text, e);
        }
    }

    /**
     * Calls a handler for each child element of the current element, and leaves the reader after the end of the
     * current element. The handler must consume the child it is given, through its end.
     *
     * @param reader  reader at the start of an element.
     * @param handler handler, which receives the local name of the child.
     * @throws XMLStreamException    if the XML is malformed.
     * @throws GeometryDataException if the handler fails.
     */
    private static void children(final XMLStreamReader reader, final Handler handler)
            throws XMLStreamException, GeometryDataException {
        while (reader.hasNext()) {
            final var event = reader.next();
            if (event == XMLStreamReader.START_ELEMENT) {
                handler.handle(reader.getLocalName());
            } else if (event == XMLStreamReader.END_ELEMENT) {
                return;
            }
        }
    }

    /**
     * Skips the current element, children included.
     *
     * @param reader reader at the start of an element. It ends after its end.
     * @throws XMLStreamException if the XML is malformed.
     */
    private static void skip(final XMLStreamReader reader) throws XMLStreamException {
        var depth = 1;
        while (depth > 0 && reader.hasNext()) {
            final var event = reader.next();
            if (event == XMLStreamReader.START_ELEMENT) {
                depth++;
            } else if (event == XMLStreamReader.END_ELEMENT) {
                depth--;
            }
        }
    }

    /**
     * Handler of the children of an element.
     */
    @FunctionalInterface
    private interface Handler {

        /**
         * Handles a child element, consuming it through its end.
         *
         * @param name local name of the child.
         * @throws XMLStreamException    if the XML is malformed.
         * @throws GeometryDataException if the child is not valid.
         */
        void handle(String name) throws XMLStreamException, GeometryDataException;
    }

    /**
     * Points of a scan.
     *
     * @param fileOffset  physical offset of the section.
     * @param recordCount number of records.
     * @param fields      fields of the prototype.
     */
    private record Points(long fileOffset, long recordCount, List<E57Field> fields) {
    }
}
