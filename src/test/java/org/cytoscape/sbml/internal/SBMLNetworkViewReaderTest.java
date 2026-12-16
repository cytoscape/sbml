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

import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.nio.file.Files;

import javax.xml.stream.XMLStreamException;

import org.cytoscape.ding.NetworkViewTestSupport;
import org.cytoscape.io.read.CyNetworkReader;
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
		assertTrue(SBMLNetworkViewReader.readDocument(xml).getModel().getNotesString().contains("text"));
	}

	/** Returns the notes, or an empty string if the parser rejects the file, which is fine too. */
	private static String readNotesWithEntity(String declaration) {
		try {
			String xml = "<!DOCTYPE sbml [" + declaration + "]>" + sbmlWithNotes("&e;");
			return SBMLNetworkViewReader.readDocument(xml).getModel().getNotesString();
		} catch (XMLStreamException e) {
			return "";
		}
	}

	private static String sbmlWithNotes(String text) {
		return "<sbml xmlns=\"http://www.sbml.org/sbml/level3/version1/core\" level=\"3\" version=\"1\"><model id=\"m\"><notes>"
				+ "<p xmlns=\"http://www.w3.org/1999/xhtml\">" + text + "</p></notes></model></sbml>";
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
