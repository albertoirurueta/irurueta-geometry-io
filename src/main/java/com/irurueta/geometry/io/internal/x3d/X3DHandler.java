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
package com.irurueta.geometry.io.internal.x3d;

import com.irurueta.geometry.io.GeometryDataException;
import java.io.IOException;

/**
 * Receiver of the events of {@link X3DClassicParser} and {@link X3DXmlParser}, which read the same node model in two
 * encodings (VRML 2.0 and X3D text, and X3D XML).
 * <p>
 * A node is {@link #beginNode(String)}, then optionally {@link #nodeName(String)} (the {@code DEF}; XML attributes can
 * come in any order, so it can arrive after other fields), its fields and its child nodes, and {@link #endNode()}.
 * A {@code USE} is a single {@link #useNode(String)}. A field is {@link #beginField(String)}, its values (numbers,
 * strings and booleans, streamed one by one so that no field is ever kept whole) and {@link #endField()}. The text
 * encoding also nests the child nodes of a field between its begin and its end ({@code children [ ... ]}), the XML
 * encoding does not (a child element has no field events).
 * <p>
 * The parsers report nothing for the parts of the file that do not describe the scene: comments, {@code PROTO},
 * {@code EXTERNPROTO}, {@code ROUTE}, the {@code head} element of XML and the declarations of fields of scripts.
 */
interface X3DHandler {

    /**
     * Starts a node.
     *
     * @param type type of the node, such as {@code Shape}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the node cannot be accepted.
     */
    void beginNode(String type) throws IOException, GeometryDataException;

    /**
     * Gives the {@code DEF} name of the node that has begun.
     *
     * @param name name.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the name cannot be accepted.
     */
    void nodeName(String name) throws IOException, GeometryDataException;

    /**
     * Uses a node that was defined before ({@code USE}). It is a whole node: there is no end event.
     *
     * @param name name given to the node by its {@code DEF}.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the use cannot be accepted.
     */
    void useNode(String name) throws IOException, GeometryDataException;

    /**
     * Ends the node that has begun last.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the node cannot be accepted.
     */
    void endNode() throws IOException, GeometryDataException;

    /**
     * Starts a field of the node that has begun last.
     *
     * @param name name of the field.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the field cannot be accepted.
     */
    void beginField(String name) throws IOException, GeometryDataException;

    /**
     * Gives a number of the current field.
     *
     * @param value value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value cannot be accepted.
     */
    void number(double value) throws IOException, GeometryDataException;

    /**
     * Gives a string of the current field.
     *
     * @param value value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value cannot be accepted.
     */
    void string(String value) throws IOException, GeometryDataException;

    /**
     * Gives a boolean of the current field.
     *
     * @param value value.
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the value cannot be accepted.
     */
    void bool(boolean value) throws IOException, GeometryDataException;

    /**
     * Ends the current field.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the field cannot be accepted.
     */
    void endField() throws IOException, GeometryDataException;

    /**
     * Ends the document: no more events follow.
     *
     * @throws IOException           if an I/O error occurs.
     * @throws GeometryDataException if the document cannot be accepted.
     */
    void endDocument() throws IOException, GeometryDataException;
}
