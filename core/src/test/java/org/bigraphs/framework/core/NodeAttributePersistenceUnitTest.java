/*
 * Copyright (c) 2026 Bigraph Toolkit Suite Developers
 * Main Developer: Dominik Grzelak
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *     http://www.apache.org/licenses/LICENSE-2.0
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.bigraphs.framework.core;

import static org.bigraphs.framework.core.factory.BigraphFactory.pureBuilder;
import static org.bigraphs.framework.core.factory.BigraphFactory.pureSignatureBuilder;
import static org.junit.jupiter.api.Assertions.*;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import javax.xml.parsers.DocumentBuilderFactory;
import org.bigraphs.framework.core.impl.BigraphEntity;
import org.bigraphs.framework.core.impl.pure.PureBigraph;
import org.bigraphs.framework.core.impl.pure.PureBigraphBuilder;
import org.bigraphs.framework.core.impl.signature.DynamicControl;
import org.bigraphs.framework.core.impl.signature.DynamicSignature;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.junit.jupiter.api.Test;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;
import org.xml.sax.InputSource;

class NodeAttributePersistenceUnitTest {

    private static final String TARGET_NODE_NAME = "v2";
    private static final String INTEGER_ATTRIBUTE = "data";
    private static final Integer INTEGER_VALUE = 1309;
    private static final String STRING_ATTRIBUTE = "label";
    private static final String STRING_VALUE = "ABC";

    @Test
    void exportIncludesIntegerAndStringNodeAttributeEntries() throws Exception {
        PureBigraph bigraph = createBigraphWithAttributes();
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        BigraphFileModelManagement.Store.asInstanceModel(bigraph, output);
        String xmi = output.toString(StandardCharsets.UTF_8);
        Document document = parseXml(xmi);

        String encodedInteger = findSerializedMapValue(document, INTEGER_ATTRIBUTE);
        String encodedString = findSerializedMapValue(document, STRING_ATTRIBUTE);

        assertAll("both map entries must be represented in XMI",
                () -> assertTrue(encodedInteger != null && !encodedInteger.isEmpty(),
                        "Missing 'data' map entry or serialized value"),
                () -> assertTrue(encodedString != null && !encodedString.isEmpty(),
                        "Missing 'label' map entry or serialized value"));
    }

    @Test
    void integerAndStringAttributesSurviveXmiRoundTripWithTheirTypes() throws IOException {
        PureBigraph bigraph = createBigraphWithAttributes();
        ByteArrayOutputStream output = new ByteArrayOutputStream();

        BigraphFileModelManagement.Store.asInstanceModel(bigraph, output);

        List<EObject> loadedContents = BigraphFileModelManagement.Load.bigraphInstanceModel(
                bigraph.getMetaModel(),
                new ByteArrayInputStream(output.toByteArray()));

        assertFalse(loadedContents.isEmpty(), "The XMI resource should contain a root EObject.");
        EObject loadedNode = findNodeByName(loadedContents.getFirst(), TARGET_NODE_NAME);
        assertNotNull(loadedNode, "Node 'v2' should be present after loading XMI.");

        Object integerValue = readNodeAttribute(loadedNode, INTEGER_ATTRIBUTE);
        Object stringValue = readNodeAttribute(loadedNode, STRING_ATTRIBUTE);

        assertAll("round-tripped attribute values and Java types",
                () -> assertInstanceOf(Integer.class, integerValue, "'data' should load as Integer, but loaded as " + typeName(integerValue)),
                () -> assertEquals(INTEGER_VALUE, integerValue),
                () -> assertInstanceOf(String.class, stringValue, "'label' should load as String, but loaded as " + typeName(stringValue)),
                () -> assertEquals(STRING_VALUE, stringValue));
    }

    @Test
    void failedExportDoesNotClearAttributesFromTheInMemoryBigraph() throws IOException {
        PureBigraph bigraph = createBigraphWithAttributes();
        BigraphEntity.NodeEntity<DynamicControl> node = findSourceNode(bigraph);

        try (OutputStream failingOutput = new OutputStream() {
            @Override
            public void write(int value) throws IOException {
                throw new IOException("Deliberate failure from the test output stream.");
            }
        }) {

            assertThrows(IOException.class,
                    () -> BigraphFileModelManagement.Store.asInstanceModel(bigraph, failingOutput));
        }

        assertAll("source model remains unchanged after a failed export",
                () -> assertEquals(INTEGER_VALUE, node.getAttributes().get(INTEGER_ATTRIBUTE)),
                () -> assertEquals(STRING_VALUE, node.getAttributes().get(STRING_ATTRIBUTE)));
    }

    @Test
    void integerAndStringAttributesAreRestoredByXmiLoading() throws IOException {
        DynamicSignature signature = pureSignatureBuilder()
                .add("A", 0)
                .add("B", 0)
                .add("C", 0)
                .create();

        PureBigraphBuilder<DynamicSignature> builder = pureBuilder(signature);
        PureBigraph original = builder.root()
                .child("A")
                .child("B")
                .child("C")
                .create();

        BigraphEntity.NodeEntity<DynamicControl> sourceNode = original.getNodes().stream()
                .filter(node -> TARGET_NODE_NAME.equals(node.getName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Source node 'v2' was not found."));

        Map<String, Object> attributes = new HashMap<>(sourceNode.getAttributes());
        attributes.put(INTEGER_ATTRIBUTE, INTEGER_VALUE);
        attributes.put(STRING_ATTRIBUTE, STRING_VALUE);
        sourceNode.setAttributes(attributes);

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        BigraphFileModelManagement.Store.asInstanceModel(original, output);
        byte[] xmiBytes = output.toByteArray();

        assertTrue(xmiBytes.length > 0, "Export should produce non-empty XMI.");

        List<EObject> loadedContents = BigraphFileModelManagement.Load.bigraphInstanceModel(
                original.getMetaModel(),
                new ByteArrayInputStream(xmiBytes));

        assertFalse(loadedContents.isEmpty(), "Loaded XMI should contain a root EObject.");
        EObject loadedNode = findNodeByName(loadedContents.getFirst(), TARGET_NODE_NAME);
        assertNotNull(loadedNode, "Node 'v2' should exist in the loaded model.");

        Object loadedInteger = readNodeAttribute(loadedNode, INTEGER_ATTRIBUTE);
        Object loadedString = readNodeAttribute(loadedNode, STRING_ATTRIBUTE);

        assertAll("attributes must preserve their Java types and values",
                () -> assertInstanceOf(Integer.class, loadedInteger, "Expected 'data' to load as Integer, but got " + typeName(loadedInteger)),
                () -> assertEquals(INTEGER_VALUE, loadedInteger),
                () -> assertInstanceOf(String.class, loadedString, "Expected 'label' to load as String, but got " + typeName(loadedString)),
                () -> assertEquals(STRING_VALUE, loadedString));

        // Also verify that exporting/loading did not alter the source model.
        assertAll("source attributes remain intact",
                () -> assertEquals(INTEGER_VALUE, sourceNode.getAttributes().get(INTEGER_ATTRIBUTE)),
                () -> assertEquals(STRING_VALUE, sourceNode.getAttributes().get(STRING_ATTRIBUTE)));
    }

    private static PureBigraph createBigraphWithAttributes() {
        DynamicSignature signature = pureSignatureBuilder()
                .add("A", 0)
                .add("B", 0)
                .add("C", 0)
                .create();

        PureBigraph bigraph = pureBuilder(signature)
                .root()
                .child("A")
                .child("B")
                .child("C")
                .create();

        BigraphEntity.NodeEntity<DynamicControl> node = findSourceNode(bigraph);
        Map<String, Object> attributes = new HashMap<>(node.getAttributes());
        attributes.put(INTEGER_ATTRIBUTE, INTEGER_VALUE);
        attributes.put(STRING_ATTRIBUTE, STRING_VALUE);
        node.setAttributes(attributes);
        return bigraph;
    }

    private static BigraphEntity.NodeEntity<DynamicControl> findSourceNode(PureBigraph bigraph) {
        return bigraph.getNodes().stream()
                .filter(node -> TARGET_NODE_NAME.equals(node.getName()))
                .findFirst()
                .orElseThrow(() -> new AssertionError(
                        "Could not find source bigraph node named '" + TARGET_NODE_NAME + "'."));
    }

    private static Document parseXml(String xml) throws Exception {
        DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
        factory.setNamespaceAware(true);
        factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
        factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
        factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
        factory.setXIncludeAware(false);
        factory.setExpandEntityReferences(false);
        return factory.newDocumentBuilder().parse(new InputSource(new StringReader(xml)));
    }

    private static String findSerializedMapValue(Document document, String key) {
        NodeList elements = document.getElementsByTagName("*");
        for (int i = 0; i < elements.getLength(); i++) {
            Element element = (Element) elements.item(i);
            if (key.equals(element.getAttribute("key"))) {
                return element.hasAttribute("value") ? element.getAttribute("value") : null;
            }
        }
        return null;
    }

    private static EObject findNodeByName(EObject modelRoot, String nodeName) {
        Iterator<EObject> contents = modelRoot.eAllContents();
        while (contents.hasNext()) {
            EObject candidate = contents.next();
            EStructuralFeature nameFeature = findFeature(candidate, "name");
            EStructuralFeature attributesFeature = findFeature(candidate, "attributes");
            if (nameFeature != null && attributesFeature != null
                    && nodeName.equals(candidate.eGet(nameFeature))) {
                return candidate;
            }
        }
        return null;
    }

    private static Object readNodeAttribute(EObject node, String key) {
        EStructuralFeature attributesFeature = findFeature(node, "attributes");
        if (attributesFeature == null) {
            throw new AssertionError("Node EClass '" + node.eClass().getName()
                    + "' has no 'attributes' feature.");
        }

        Object rawAttributes = node.eGet(attributesFeature);
        if (rawAttributes instanceof Map<?, ?> attributes) {
            if (attributes.containsKey(key)) {
                return attributes.get(key);
            }
        }

        if (rawAttributes instanceof Iterable<?>) {
            for (Object entry : (Iterable<?>) rawAttributes) {
                if (entry instanceof Map.Entry<?, ?> mapEntry) {
                    if (key.equals(mapEntry.getKey())) {
                        return mapEntry.getValue();
                    }
                }
                if (entry instanceof EObject entryObject) {
                    EStructuralFeature keyFeature = findFeature(entryObject, "key");
                    EStructuralFeature valueFeature = findFeature(entryObject, "value");
                    if (keyFeature != null && valueFeature != null
                            && key.equals(entryObject.eGet(keyFeature))) {
                        return entryObject.eGet(valueFeature);
                    }
                }
            }
        }

        throw new AssertionError("Attribute '" + key + "' was not found on node '"
                + node.eClass().getName() + "'. Raw attributes: " + rawAttributes);
    }

    private static EStructuralFeature findFeature(EObject object, String featureName) {
        for (EStructuralFeature feature : object.eClass().getEAllStructuralFeatures()) {
            if (featureName.equals(feature.getName())) {
                return feature;
            }
        }
        return null;
    }

    private static String typeName(Object value) {
        return value == null ? "null" : value.getClass().getName();
    }
}
