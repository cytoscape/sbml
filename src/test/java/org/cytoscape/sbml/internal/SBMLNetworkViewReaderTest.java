package org.cytoscape.sbml.internal;

/*
 * #%L
 * Cytoscape SBML Impl (sbml-impl)
 * $Id:$
 * $HeadURL:$
 * %%
 * Copyright (C) 2006 - 2013 The Cytoscape Consortium
 * %%
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser General Public License as 
 * published by the Free Software Foundation, either version 2.1 of the 
 * License, or (at your option) any later version.
 * 
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Lesser Public License for more details.
 * 
 * You should have received a copy of the GNU General Lesser Public 
 * License along with this program.  If not, see
 * <http://www.gnu.org/licenses/lgpl-2.1.html>.
 * #L%
 */

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.contains;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;

import javax.xml.stream.XMLStreamException;

import org.cytoscape.ding.NetworkViewTestSupport;
import org.cytoscape.io.read.CyNetworkReader;
import org.cytoscape.model.CyEdge;
import org.cytoscape.model.CyNetwork;
import org.cytoscape.model.CyNetworkFactory;
import org.cytoscape.model.CyNode;
import org.cytoscape.model.CyRow;
import org.cytoscape.model.NetworkTestSupport;
import org.cytoscape.view.model.CyNetworkViewFactory;
import org.cytoscape.work.TaskIterator;
import org.cytoscape.work.TaskMonitor;
import org.junit.Before;
import org.junit.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

@SuppressWarnings("nls")
public class SBMLNetworkViewReaderTest {
	@Mock TaskMonitor taskMonitor;
	
	private CyNetworkFactory networkFactory;
	private CyNetworkViewFactory networkViewFactory;

	@Before
	public void setUp() {
		MockitoAnnotations.initMocks(this);
		
		networkFactory = new NetworkTestSupport().getNetworkFactory();
		networkViewFactory = new NetworkViewTestSupport().getNetworkViewFactory();
	}
	
	
	CyNetworkReader createReader(File file) throws IOException {
		SBMLNetworkViewReader reader = new SBMLNetworkViewReader(new FileInputStream(file), networkFactory, networkViewFactory);
		reader.setTaskIterator(new TaskIterator(reader));
		return reader;
	}

	@Test
	public void testSBMLLevel2() throws Exception {
		File file = new File("src/test/resources/BIOMD0000000003.xml");
		CyNetworkReader reader = createReader(file);
		reader.run(taskMonitor);
		CyNetwork[] networks = reader.getNetworks();
		
		assertNotNull(networks);
		assertEquals(1, networks.length);
		
		CyNetwork network = networks[0];
		assertNotNull(network);
		
		CyNetwork model = network;
		assertNotNull(model);
		
		assertEquals(10, model.getNodeCount());
		assertEquals(8, model.getEdgeCount());
		
		CyNode cyclin = findNodeById("C", model);
		assertNotNull(cyclin);
		CyRow attributes = network.getRow(cyclin);
		assertEquals("Cyclin", attributes.get(SBMLNetworkViewReader.NODE_NAME_ATTR_LABEL, String.class));
		assertEquals((Double) 0.01, attributes.get(SBMLNetworkViewReader.SBML_INITIAL_CONCENTRATION_ATTR, Double.class));
	}

	/** JSBML fails on this kinetic law if its debug logging is on, as it is by default in Cytoscape. */
	@Test
	public void testKineticLawWithTwoOperands() throws Exception {
		CyNetworkReader reader = createReader(new File("src/test/resources/kineticLawTwoOperands.xml"));
		reader.run(taskMonitor);
		
		CyNetwork network = reader.getNetworks()[0];
		assertEquals(2, network.getNodeCount());
		assertEquals(1, network.getEdgeCount());
		assertNotNull(findNodeById("r", network));
	}

	@Test
	public void testKineticLawParameters() throws Exception {
		CyNetworkReader reader = createReader(new File("src/test/resources/BIOMD0000000003.xml"));
		reader.run(taskMonitor);
		CyNetwork network = reader.getNetworks()[0];
		
		// Two parameters in one reaction, neither with a name
		CyRow reaction7 = network.getRow(findNodeById("reaction7", network));
		assertEquals((Double) 0.005, reaction7.get("kineticLaw-K4", Double.class));
		assertEquals((Double) 0.5, reaction7.get("kineticLaw-V4", Double.class));
		
		// Ids that differ only in case
		CyRow reaction2 = network.getRow(findNodeById("reaction2", network));
		CyRow reaction3 = network.getRow(findNodeById("reaction3", network));
		assertEquals((Double) 0.01, reaction2.get("kineticLaw-kd", Double.class));
		assertNull(reaction2.get("kineticLaw-Kd (2)", Double.class));
		assertEquals((Double) 0.02, reaction3.get("kineticLaw-Kd (2)", Double.class));
		assertNull(reaction3.get("kineticLaw-kd", Double.class));
		
		// No units in this file, so no units columns
		assertNull(network.getDefaultNodeTable().getColumn("kineticLaw-K4-units"));
	}

	@Test
	public void testKineticLawParameterUnitsAndUnsetValue() throws Exception {
		CyNetworkReader reader = createReader(new File("src/test/resources/kineticLawParameters.xml"));
		reader.run(taskMonitor);
		CyNetwork network = reader.getNetworks()[0];
		
		CyRow reaction = network.getRow(findNodeById("r", network));
		// Both have the same name, so only the ids tell them apart
		assertEquals((Double) 1.0, reaction.get("kineticLaw-k1", Double.class));
		assertEquals("dimensionless", reaction.get("kineticLaw-k1-units", String.class));
		assertEquals((Double) 7.0, reaction.get("kineticLaw-k2", Double.class));
		assertNull(network.getDefaultNodeTable().getColumn("kineticLaw-k2-units"));
		assertNull(network.getDefaultNodeTable().getColumn("kineticLaw-k3"));
	}

	@Test
	public void testExternalEntityIsNotRead() throws Exception {
		File secret = File.createTempFile("sbml", ".txt");
		try {
			Files.write(secret.toPath(), "SECRET".getBytes("UTF-8"));
			String notes = readNotesWithEntity("<!ENTITY e SYSTEM \"" + secret.toURI() + "\">");
			assertFalse(notes, notes.contains("SECRET"));
		} finally {
			secret.delete();
		}
	}

	@Test
	public void testInternalEntityIsNotExpanded() throws Exception {
		String notes = readNotesWithEntity("<!ENTITY e \"EXPANDED\">");
		assertFalse(notes, notes.contains("EXPANDED"));
	}

	@Test
	public void testDoctypeWithoutEntitiesIsAccepted() throws Exception {
		String xml = "<!DOCTYPE sbml SYSTEM \"file:/does/not/exist.dtd\">" + sbmlWithNotes("text");
		assertTrue(readNotes(xml).contains("text"));
	}

	/** Returns the notes, or an empty string if the parser rejects the file, which is fine too. */
	private static String readNotesWithEntity(String declaration) throws Exception {
		try {
			String xml = "<!DOCTYPE sbml [" + declaration + "]>" + sbmlWithNotes("&e;");
			return readNotes(xml);
		} catch (XMLStreamException e) {
			return "";
		}
	}

	private static String readNotes(String xml) throws Exception {
		InputStream stream = new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8));
		return SBMLNetworkViewReader.readDocument(stream).getModel().getNotesString();
	}

	private static String sbmlWithNotes(String text) {
		return "<sbml xmlns=\"http://www.sbml.org/sbml/level3/version1/core\" level=\"3\" version=\"1\"><model id=\"m\"><notes>"
				+ "<p xmlns=\"http://www.w3.org/1999/xhtml\">" + text + "</p></notes></model></sbml>";
	}

	@Test
	public void testBlankNamesAndUnsetValues() throws Exception {
		CyNetwork network = read(smallModel());
		
		CyRow a = network.getRow(findNodeById("A", network));
		assertEquals("A", a.get(CyNetwork.NAME, String.class));
		assertNull(a.get(SBMLNetworkViewReader.SBML_INITIAL_CONCENTRATION_ATTR, Double.class));
		assertNull(a.get(SBMLNetworkViewReader.SBML_INITIAL_AMOUNT_ATTR, Double.class));
		assertNull(a.get(SBMLNetworkViewReader.SBML_CHARGE_ATTR, Integer.class));
		
		CyRow b = network.getRow(findNodeById("B", network));
		assertEquals("Product", b.get(CyNetwork.NAME, String.class));
		assertEquals((Double) 0.0, b.get(SBMLNetworkViewReader.SBML_INITIAL_AMOUNT_ATTR, Double.class));
		assertNull(b.get(SBMLNetworkViewReader.SBML_INITIAL_CONCENTRATION_ATTR, Double.class));
		
		assertEquals("r", network.getRow(findNodeById("r", network)).get(CyNetwork.NAME, String.class));
	}

	@Test
	public void testChargeIsKept() throws Exception {
		String xml = "<sbml xmlns='http://www.sbml.org/sbml/level2' level='2' version='1'><model id='m'>"
				+ "<listOfCompartments><compartment id='c'/></listOfCompartments><listOfSpecies>"
				+ "<species id='A' compartment='c' charge='0'/><species id='B' compartment='c' charge='-2'/>"
				+ "<species id='C' compartment='c'/></listOfSpecies></model></sbml>";
		CyNetwork network = read(xml);
		assertEquals((Integer) 0, getNodeValue(network, "A", SBMLNetworkViewReader.SBML_CHARGE_ATTR, Integer.class));
		assertEquals((Integer) (-2), getNodeValue(network, "B", SBMLNetworkViewReader.SBML_CHARGE_ATTR, Integer.class));
		assertNull(getNodeValue(network, "C", SBMLNetworkViewReader.SBML_CHARGE_ATTR, Integer.class));
	}

	@Test
	public void testEdgesFollowTheReaction() throws Exception {
		CyNetwork network = read(smallModel());
		CyNode a = findNodeById("A", network);
		CyNode b = findNodeById("B", network);
		CyNode e = findNodeById("E", network);
		CyNode r = findNodeById("r", network);
		assertEquals(3, network.getEdgeCount());
		
		CyRow reactant = getOnlyEdge(network, a, r);
		assertEquals("reaction-reactant", reactant.get(CyEdge.INTERACTION, String.class));
		assertEquals("reaction-reactant", reactant.get(SBMLNetworkViewReader.INTERACTION_TYPE_ATTR, String.class));
		assertEquals("A (reaction-reactant) r", reactant.get(CyNetwork.NAME, String.class));
		assertEquals((Double) 2.0, reactant.get(SBMLNetworkViewReader.SBML_STOICHIOMETRY_ATTR, Double.class));
		
		CyRow product = getOnlyEdge(network, r, b);
		assertEquals("reaction-product", product.get(CyEdge.INTERACTION, String.class));
		assertEquals("r (reaction-product) Product", product.get(CyNetwork.NAME, String.class));
		// Level 3 has no default
		assertNull(product.get(SBMLNetworkViewReader.SBML_STOICHIOMETRY_ATTR, Double.class));
		
		CyRow modifier = getOnlyEdge(network, e, r);
		assertEquals("reaction-modifier", modifier.get(CyEdge.INTERACTION, String.class));
		assertNull(modifier.get(SBMLNetworkViewReader.SBML_STOICHIOMETRY_ATTR, Double.class));
		
		assertEquals(false, getNodeValue(network, "r", SBMLNetworkViewReader.SBML_REVERSIBLE_ATTR, Boolean.class));
		assertNull(getNodeValue(network, "A", SBMLNetworkViewReader.SBML_REVERSIBLE_ATTR, Boolean.class));
	}

	@Test
	public void testLevel2DefaultsAndStoichiometryFormula() throws Exception {
		String xml = "<sbml xmlns='http://www.sbml.org/sbml/level2/version4' level='2' version='4'><model id='m'>"
				+ "<listOfCompartments><compartment id='c'/></listOfCompartments><listOfSpecies>"
				+ "<species id='A' compartment='c'/><species id='B' compartment='c'/></listOfSpecies><listOfReactions>"
				+ "<reaction id='r'><listOfReactants><speciesReference species='A'/></listOfReactants><listOfProducts>"
				+ "<speciesReference species='B'><stoichiometryMath><math xmlns='http://www.w3.org/1998/Math/MathML'>"
				+ "<ci>c</ci></math></stoichiometryMath></speciesReference></listOfProducts></reaction>"
				+ "</listOfReactions></model></sbml>";
		CyNetwork network = read(xml);
		CyNode r = findNodeById("r", network);
		assertEquals((Double) 1.0, getOnlyEdge(network, findNodeById("A", network), r)
				.get(SBMLNetworkViewReader.SBML_STOICHIOMETRY_ATTR, Double.class));
		assertNull(getOnlyEdge(network, r, findNodeById("B", network))
				.get(SBMLNetworkViewReader.SBML_STOICHIOMETRY_ATTR, Double.class));
		assertEquals(true, getNodeValue(network, "r", SBMLNetworkViewReader.SBML_REVERSIBLE_ATTR, Boolean.class));
	}

	@Test
	public void testModelParameters() throws Exception {
		CyNetwork network = read(smallModel());
		CyRow row = network.getRow(network);
		assertEquals((Double) 1.5, row.get("parameter-k", Double.class));
		assertEquals("dimensionless", row.get("parameter-k-units", String.class));
		assertEquals((Double) 2.5, row.get("parameter-K (2)", Double.class));
		assertNull(network.getDefaultNetworkTable().getColumn("parameter-unset"));
	}

	@Test
	public void testUnknownSpeciesIsSkippedWithWarning() throws Exception {
		CyNetwork network = read(smallModel().replace("species='E'", "species='ZZ'"));
		assertEquals(4, network.getNodeCount());
		assertEquals(2, network.getEdgeCount());
		verify(taskMonitor).showMessage(eq(TaskMonitor.Level.WARN), contains("ZZ"));
	}

	@Test
	public void testFileWithoutModel() throws Exception {
		try {
			read("<sbml xmlns='http://www.sbml.org/sbml/level3/version1/core' level='3' version='1'/>");
			fail("Expected an exception");
		} catch (IOException e) {
			assertTrue(e.getMessage(), e.getMessage().contains("does not contain a model"));
		}
	}

	@Test
	public void testEncodings() throws Exception {
		String xml = smallModel().replace("name='Product'", "name='caf\u00e9'");
		for (String encoding : new String[] { "UTF-8", "ISO-8859-1", "UTF-16" }) {
			String declared = "<?xml version='1.0' encoding='" + encoding + "'?>" + xml;
			assertEquals(encoding, "caf\u00e9", readProductName(declared.getBytes(encoding)));
		}
		assertEquals("caf\u00e9", readProductName(xml.getBytes(StandardCharsets.UTF_8)));
		assertEquals("caf\u00e9", readProductName(("\ufeff" + xml).getBytes(StandardCharsets.UTF_8)));
		// Wrong declaration: the character is lost, but the rest of the file is still read
		String wrong = "<?xml version='1.0' encoding='UTF-8'?>" + xml;
		assertEquals("caf\ufffd", readProductName(wrong.getBytes(StandardCharsets.ISO_8859_1)));
	}

	@Test
	public void testCancel() throws Exception {
		CyNetworkReader reader = createReader(new File("src/test/resources/BIOMD0000000003.xml"));
		reader.cancel();
		reader.run(taskMonitor);
		assertEquals(0, reader.getNetworks().length);
	}

	private String readProductName(byte[] bytes) throws Exception {
		return getNodeValue(read(bytes), "B", CyNetwork.NAME, String.class);
	}

	private CyNetwork read(String xml) throws Exception {
		return read(xml.getBytes(StandardCharsets.UTF_8));
	}

	private CyNetwork read(byte[] bytes) throws Exception {
		SBMLNetworkViewReader reader = new SBMLNetworkViewReader(new ByteArrayInputStream(bytes), networkFactory,
				networkViewFactory);
		reader.run(taskMonitor);
		return reader.getNetworks()[0];
	}

	/** A + (E) -> B, where only B has a name. */
	private static String smallModel() {
		String species = " compartment='c' hasOnlySubstanceUnits='false' boundaryCondition='false' constant='false'";
		return "<sbml xmlns='http://www.sbml.org/sbml/level3/version1/core' level='3' version='1'><model id='m'>"
				+ "<listOfCompartments><compartment id='c' constant='true'/></listOfCompartments><listOfSpecies>"
				+ "<species id='A'" + species + "/><species id='B' name='Product' initialAmount='0'" + species + "/>"
				+ "<species id='E'" + species + "/></listOfSpecies><listOfParameters>"
				+ "<parameter id='k' value='1.5' units='dimensionless' constant='true'/>"
				+ "<parameter id='K' value='2.5' constant='true'/><parameter id='unset' constant='true'/>"
				+ "</listOfParameters><listOfReactions><reaction id='r' reversible='false' fast='false'>"
				+ "<listOfReactants><speciesReference species='A' stoichiometry='2' constant='true'/></listOfReactants>"
				+ "<listOfProducts><speciesReference species='B' constant='true'/></listOfProducts>"
				+ "<listOfModifiers><modifierSpeciesReference species='E'/></listOfModifiers>"
				+ "</reaction></listOfReactions></model></sbml>";
	}

	private static CyRow getOnlyEdge(CyNetwork network, CyNode source, CyNode target) {
		List<CyEdge> edges = network.getConnectingEdgeList(source, target, CyEdge.Type.DIRECTED);
		assertEquals(1, edges.size());
		assertEquals(source, edges.get(0).getSource());
		assertEquals(target, edges.get(0).getTarget());
		return network.getRow(edges.get(0));
	}

	private <T> T getNodeValue(CyNetwork network, String sbmlId, String column, Class<T> type) {
		return network.getRow(findNodeById(sbmlId, network)).get(column, type);
	}

	private CyNode findNodeById(String sbmlId, CyNetwork network) {
		for (CyNode node : network.getNodeList()) {
			CyRow attributes = network.getRow(node);
			String id = attributes.get(SBMLNetworkViewReader.SBML_ID_ATTR, String.class);
			if (id.equals(sbmlId)) {
				return node;
			}
		}
		return null;
	}
}
