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

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import javax.xml.stream.XMLEventReader;
import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamException;
import javax.xml.stream.XMLStreamReader;

import org.cytoscape.io.read.CyNetworkReader;
import org.cytoscape.model.CyEdge;
import org.cytoscape.model.CyNetwork;
import org.cytoscape.model.CyNetworkFactory;
import org.cytoscape.model.CyNode;
import org.cytoscape.model.CyRow;
import org.cytoscape.model.CyTable;
import org.cytoscape.view.model.CyNetworkView;
import org.cytoscape.view.model.CyNetworkViewFactory;
import org.cytoscape.work.AbstractTask;
import org.cytoscape.work.TaskMonitor;
import org.sbml.jsbml.KineticLaw;
import org.sbml.jsbml.LocalParameter;
import org.sbml.jsbml.Model;
import org.sbml.jsbml.ModifierSpeciesReference;
import org.sbml.jsbml.NamedSBase;
import org.sbml.jsbml.Parameter;
import org.sbml.jsbml.QuantityWithUnit;
import org.sbml.jsbml.Reaction;
import org.sbml.jsbml.SBMLDocument;
import org.sbml.jsbml.SimpleSpeciesReference;
import org.sbml.jsbml.Species;
import org.sbml.jsbml.SpeciesReference;
import org.sbml.jsbml.xml.stax.SBMLReader;

import com.ctc.wstx.stax.WstxInputFactory;

public class SBMLNetworkViewReader extends AbstractTask implements CyNetworkReader {
	static final String NODE_NAME_ATTR_LABEL = "name"; //$NON-NLS-1$

	static final String INTERACTION_TYPE_ATTR = "interaction type"; //$NON-NLS-1$
	
	static final String SBML_TYPE_ATTR = "sbml type"; //$NON-NLS-1$

	static final String SBML_ID_ATTR = "sbml id"; //$NON-NLS-1$

	static final String SBML_INITIAL_CONCENTRATION_ATTR = "sbml initial concentration"; //$NON-NLS-1$

	static final String SBML_INITIAL_AMOUNT_ATTR = "sbml initial amount"; //$NON-NLS-1$

	static final String SBML_CHARGE_ATTR = "sbml charge"; //$NON-NLS-1$

	static final String SBML_COMPARTMENT_ATTR = "sbml compartment"; //$NON-NLS-1$

	static final String SBML_REVERSIBLE_ATTR = "sbml reversible"; //$NON-NLS-1$

	static final String SBML_STOICHIOMETRY_ATTR = "sbml stoichiometry"; //$NON-NLS-1$

	static final String SBML_TYPE_SPECIES = "species"; //$NON-NLS-1$

	static final String SBML_TYPE_REACTION = "reaction"; //$NON-NLS-1$

	static final String INTERACTION_TYPE_REACTION_PRODUCT = "reaction-product"; //$NON-NLS-1$

	static final String INTERACTION_TYPE_REACTION_REACTANT = "reaction-reactant"; //$NON-NLS-1$

	static final String INTERACTION_TYPE_REACTION_MODIFIER = "reaction-modifier"; //$NON-NLS-1$

	static final String KINETIC_LAW_ATTR_TEMPLATE = "kineticLaw-%1$s"; //$NON-NLS-1$

	static final String KINETIC_LAW_UNITS_ATTR_TEMPLATE = "kineticLaw-%1$s-units"; //$NON-NLS-1$

	static final String MODEL_PARAMETER_ATTR_TEMPLATE = "parameter-%1$s"; //$NON-NLS-1$

	static final String MODEL_PARAMETER_UNITS_ATTR_TEMPLATE = "parameter-%1$s-units"; //$NON-NLS-1$
	
	private final InputStream stream;
	private final CyNetworkFactory networkFactory;
	private final CyNetworkViewFactory viewFactory;

	private CyNetwork network;

	public SBMLNetworkViewReader(InputStream stream, CyNetworkFactory networkFactory, CyNetworkViewFactory viewFactory) {
		this.stream = stream;
		this.networkFactory = networkFactory;
		this.viewFactory = viewFactory;
	}

	@Override
	public void run(TaskMonitor taskMonitor) throws Exception {
		taskMonitor.setTitle("Import SBML"); //$NON-NLS-1$
		taskMonitor.setStatusMessage("Reading file..."); //$NON-NLS-1$
		taskMonitor.setProgress(0.0);
		
		SBMLDocument document = readDocument(stream);
		Model model = document == null ? null : document.getModel();
		if (model == null)
			throw new IOException("This SBML file does not contain a model."); //$NON-NLS-1$
		if (cancelled)
			return;
		
		taskMonitor.setStatusMessage("Creating network..."); //$NON-NLS-1$
		taskMonitor.setProgress(0.5);
		
		CyNetwork newNetwork = networkFactory.createNetwork();
		checkNodeSchema(newNetwork.getDefaultNodeTable());
		checkEdgeSchema(newNetwork.getDefaultEdgeTable());
		addModelParameters(newNetwork, model);
		
		// Create a node for each Species
		Map<String, CyNode> speciesById = new HashMap<String, CyNode>();
		for (Species species : model.getListOfSpecies()) {
			if (cancelled)
				return;
			CyNode node = newNetwork.addNode();
			speciesById.put(species.getId(), node);
			CyRow attributes = newNetwork.getRow(node);
			attributes.set(NODE_NAME_ATTR_LABEL, getNameOrId(species));
			attributes.set(SBML_TYPE_ATTR, SBML_TYPE_SPECIES);
			attributes.set(SBML_ID_ATTR, species.getId());
			
			if (species.isSetInitialConcentration())
				attributes.set(SBML_INITIAL_CONCENTRATION_ATTR, species.getInitialConcentration());
			if (species.isSetInitialAmount())
				attributes.set(SBML_INITIAL_AMOUNT_ATTR, species.getInitialAmount());
			if (species.isSetCharge())
				attributes.set(SBML_CHARGE_ATTR, species.getCharge());
			if (species.isSetCompartment())
				attributes.set(SBML_COMPARTMENT_ATTR, species.getCompartment());
		}
		
		Map<String, String> parameterLabels = new HashMap<String, String>();
		Set<String> unknownSpecies = new LinkedHashSet<String>();
		int reactionCount = model.getReactionCount();
		int reactionsDone = 0;
		
		// Create a node for each Reaction
		for (Reaction reaction : model.getListOfReactions()) {
			if (cancelled)
				return;
			CyNode node = newNetwork.addNode();
			CyRow attributes = newNetwork.getRow(node);
			attributes.set(NODE_NAME_ATTR_LABEL, getNameOrId(reaction));
			attributes.set(SBML_TYPE_ATTR, SBML_TYPE_REACTION);
			attributes.set(SBML_ID_ATTR, reaction.getId());
			// Before Level 3 this has a default, so it always has a value
			if (reaction.isSetReversible() || reaction.getLevel() < 3)
				attributes.set(SBML_REVERSIBLE_ATTR, reaction.getReversible());
			
			for (SpeciesReference product : reaction.getListOfProducts())
				addEdge(newNetwork, node, product, INTERACTION_TYPE_REACTION_PRODUCT, speciesById, unknownSpecies);
			for (SpeciesReference reactant : reaction.getListOfReactants())
				addEdge(newNetwork, node, reactant, INTERACTION_TYPE_REACTION_REACTANT, speciesById, unknownSpecies);
			for (ModifierSpeciesReference modifier : reaction.getListOfModifiers())
				addEdge(newNetwork, node, modifier, INTERACTION_TYPE_REACTION_MODIFIER, speciesById, unknownSpecies);
			
			KineticLaw law = reaction.getKineticLaw();
			if (law != null) {
				for (LocalParameter parameter : law.getListOfLocalParameters()) {
					setParameter(attributes, parameter, parameterLabels, KINETIC_LAW_ATTR_TEMPLATE,
							KINETIC_LAW_UNITS_ATTR_TEMPLATE);
				}
			}
			taskMonitor.setProgress(0.5 + 0.5 * ++reactionsDone / reactionCount);
		}
		
		if (!unknownSpecies.isEmpty()) {
			taskMonitor.showMessage(TaskMonitor.Level.WARN,
					"Some reactions refer to species that are not in the model. These edges were left out. Species: " //$NON-NLS-1$
							+ String.join(", ", unknownSpecies)); //$NON-NLS-1$
		}
		network = newNetwork;
	}

	/**
	 * Adds the edge between a reaction and one of its species. Edges follow the flow of the reaction: reactants and
	 * modifiers point to the reaction, and the reaction points to its products.
	 * 
	 * @param unknownSpecies if the species is not in the model, its id is added to this and no edge is created
	 */
	private static void addEdge(CyNetwork network, CyNode reactionNode, SimpleSpeciesReference reference,
			String interaction, Map<String, CyNode> speciesById, Set<String> unknownSpecies) {
		CyNode speciesNode = speciesById.get(reference.getSpecies());
		if (speciesNode == null) {
			unknownSpecies.add(reference.isSetSpecies() ? reference.getSpecies() : "(none given)"); //$NON-NLS-1$
			return;
		}
		
		boolean isProduct = INTERACTION_TYPE_REACTION_PRODUCT.equals(interaction);
		CyNode source = isProduct ? reactionNode : speciesNode;
		CyNode target = isProduct ? speciesNode : reactionNode;
		CyRow attributes = network.getRow(network.addEdge(source, target, true));
		attributes.set(CyEdge.INTERACTION, interaction);
		attributes.set(INTERACTION_TYPE_ATTR, interaction);
		attributes.set(CyNetwork.NAME, getNodeName(network, source) + " (" + interaction + ") " //$NON-NLS-1$ //$NON-NLS-2$
				+ getNodeName(network, target));
		
		if (reference instanceof SpeciesReference) {
			SpeciesReference speciesReference = (SpeciesReference) reference;
			double stoichiometry = speciesReference.getStoichiometry();
			// With a formula (Level 2), the number is not known here
			if (!Double.isNaN(stoichiometry) && !speciesReference.isSetStoichiometryMath())
				attributes.set(SBML_STOICHIOMETRY_ATTR, stoichiometry);
		}
	}

	/** Adds the parameters that belong to the whole model, not to one reaction, to the network table. */
	private static void addModelParameters(CyNetwork network, Model model) {
		CyRow attributes = network.getRow(network);
		Map<String, String> labels = new HashMap<String, String>();
		for (Parameter parameter : model.getListOfParameters())
			setParameter(attributes, parameter, labels, MODEL_PARAMETER_ATTR_TEMPLATE, MODEL_PARAMETER_UNITS_ATTR_TEMPLATE);
	}

	private static void setParameter(CyRow attributes, QuantityWithUnit parameter, Map<String, String> labelsById,
			String valueTemplate, String unitsTemplate) {
		String label = getParameterLabel(parameter, labelsById);
		if (parameter.isSetValue()) {
			String key = String.format(valueTemplate, label);
			checkSchema(attributes.getTable(), key, Double.class);
			attributes.set(key, parameter.getValue());
		}
		if (parameter.isSetUnits()) {
			String unitsKey = String.format(unitsTemplate, label);
			checkSchema(attributes.getTable(), unitsKey, String.class);
			attributes.set(unitsKey, parameter.getUnits());
		}
	}

	/** Names are optional in SBML, ids are not. */
	private static String getNameOrId(NamedSBase element) {
		String name = element.getName();
		return name == null || name.trim().isEmpty() ? element.getId() : name;
	}

	private static String getNodeName(CyNetwork network, CyNode node) {
		return network.getRow(node).get(NODE_NAME_ATTR_LABEL, String.class);
	}
	
	/**
	 * Returns the label that identifies a parameter in column names. This is its id, because the name is
	 * optional and need not be unique. Column names ignore case but SBML ids do not, so if an id differs only in case
	 * from an earlier one (e.g. "kd" and "Kd"), it gets a number: "Kd (2)".
	 * 
	 * @param labelsById the labels used so far for this kind of parameter; a new label is added to it
	 */
	private static String getParameterLabel(QuantityWithUnit parameter, Map<String, String> labelsById) {
		String id = parameter.getId();
		String label = labelsById.get(id);
		if (label == null) {
			int sameIgnoringCase = 0;
			for (String otherId : labelsById.keySet()) {
				if (otherId.equalsIgnoreCase(id))
					sameIgnoringCase++;
			}
			label = sameIgnoringCase == 0 ? id : id + " (" + (sameIgnoringCase + 1) + ")";
			labelsById.put(id, label);
		}
		return label;
	}

	private static void checkEdgeSchema(CyTable table) {
		checkSchema(table, INTERACTION_TYPE_ATTR, String.class);
		checkSchema(table, SBML_STOICHIOMETRY_ATTR, Double.class);
	}

	private static void checkNodeSchema(CyTable table) {
		checkSchema(table, SBML_TYPE_ATTR, String.class);
		checkSchema(table, SBML_ID_ATTR, String.class);
		checkSchema(table, SBML_INITIAL_CONCENTRATION_ATTR, Double.class);
		checkSchema(table, SBML_INITIAL_AMOUNT_ATTR, Double.class);
		checkSchema(table, SBML_CHARGE_ATTR, Integer.class);
		checkSchema(table, SBML_COMPARTMENT_ATTR, String.class);
		checkSchema(table, SBML_REVERSIBLE_ATTR, Boolean.class);
	}

	private static <T> void checkSchema(CyTable table, String attributeName, Class<T> type) {
		if (table.getColumn(attributeName) == null)
			table.createColumn(attributeName, type, false);
	}

	/** Creates an XML parser factory that ignores DTDs and external entities. */
	static XMLInputFactory createXMLInputFactory() {
		XMLInputFactory factory = new WstxInputFactory();
		factory.setProperty(XMLInputFactory.SUPPORT_DTD, Boolean.FALSE);
		factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, Boolean.FALSE);
		return factory;
	}

	/**
	 * Parses SBML with DTDs and external entities turned off, so that a file cannot make Cytoscape read local files
	 * or fetch URLs.
	 * <p>
	 * JSBML's own methods try to turn these off too, but they first set "com.ctc.wstx.maxElementDepth". Cytoscape's
	 * Woodstox (4.0.5) does not know that property and throws an exception, which JSBML ignores, skipping the rest of
	 * the settings. So do not use JSBML.readSBMLFromString() or similar here.
	 */
	static SBMLDocument readDocument(InputStream source) throws IOException, XMLStreamException {
		byte[] bytes;
		try {
			bytes = source.readAllBytes();
		} finally {
			source.close();
		}
		
		XMLInputFactory factory = createXMLInputFactory();
		// Decode the text here and not in the parser, which rejects the whole file if it has a wrong byte in a name
		Reader text = new InputStreamReader(new ByteArrayInputStream(bytes), getEncoding(factory, bytes));
		XMLEventReader reader = factory.createXMLEventReader(text);
		try {
			return new SBMLReader().readSBML(reader);
		} finally {
			reader.close();
		}
	}

	/** Returns the encoding given by the XML declaration or the first bytes of the file; by default this is UTF-8. */
	private static String getEncoding(XMLInputFactory factory, byte[] bytes) throws XMLStreamException {
		XMLStreamReader reader = factory.createXMLStreamReader(new ByteArrayInputStream(bytes));
		try {
			String encoding = reader.getEncoding();
			return encoding == null ? "UTF-8" : encoding; //$NON-NLS-1$
		} finally {
			reader.close();
		}
	}

	@Override
	public CyNetwork[] getNetworks() {
		return network == null ? new CyNetwork[0] : new CyNetwork[] { network };
	}

	@Override
	public CyNetworkView buildCyNetworkView(CyNetwork network) {
		return viewFactory.createNetworkView(network);
	}
}
