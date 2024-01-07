/*
 * Copyright (C) 2024 peter.
 *
 * This library is free software; you can redistribute it and/or
 * modify it under the terms of the GNU Lesser General Public
 * License as published by the Free Software Foundation; either
 * version 2.1 of the License, or (at your option) any later version.
 *
 * This library is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the GNU
 * Lesser General Public License for more details.
 *
 * You should have received a copy of the GNU Lesser General Public
 * License along with this library; if not, write to the Free Software
 * Foundation, Inc., 51 Franklin Street, Fifth Floor, Boston,
 * MA 02110-1301  USA
 */
package org.fimalib.calc.formula.nodes;

import org.fimalib.calc.formula.FormulaException;
import org.fimalib.calc.Number;
import org.fimalib.calc.FiMaLibCalcException;
import java.util.HashMap;

/**
 * This class is the base class for all formula node classes
 * 
 * @author Peter Werno
 */
public abstract class Node {
    /*
    * Definitions for the level value that should be returned by the
    * method getLevel.
    * This is useful when reconstructing the string representation of the
    * formula, as it can be used to determine wether or not brackets need to 
    * be used.
    */
    public static final int LEVEL_LOGIC             = 1;
    public static final int LEVEL_ADDITION          = 2;
    public static final int LEVEL_MULTIPLICATION    = 3;
    public static final int LEVEL_EXPONENTIAL       = 4;
    public static final int LEVEL_FUNCTION_CONST    = 5;
    
    int nodeCount;
    Node[] subNodes;
    
    /**
     * Creates a new instance of Node with a given number of subnodes
     * 
     * @param nodeCount (int) the number of subnodes
     */
    public Node(int nodeCount) {
        this.nodeCount = nodeCount;
        if(this.nodeCount > 0) {
            this.subNodes = new Node[nodeCount];
        }
    }
    
    /**
     * Returns the number of subnodes for the node
     * 
     * @return the number of subnodes (int)
     */
    public int getNodeCount() {
        return this.nodeCount;
    }
    
    /**
     * Returns the required subnode
     * 
     * @param num (int) the node-number
     * @return the subnode (Node)
     * @throws FormulaException 
     */
    public Node getNode(int num) throws FormulaException {
        if((num < 0) || (num >= this.nodeCount))
            throw new FormulaException("Node " + this.getName() + " has only " + nodeCount + " subnodes");
        
        return this.subNodes[num];
    }
    
    /**
     * Sets the subnode
     * 
     * @param num (int) the node-number
     * @param node (Node) the new subnode
     * @throws FormulaException 
     */
    public void setNode(int num, Node node) throws FormulaException {
        if((num < 0) || (num >= this.nodeCount))
            throw new FormulaException("Node " + this.getName() + " has only " + nodeCount + " subnodes");
        
        this.subNodes[num] = node;
    }
    
    /**
     * Returns all sub-nodes in an array.
     * By default, this will only be the left and right subnodes, but may be
     * overwritten by nodes that take more than two subnodes (e.g. functions
     * like min, max sum, etc.)
     * 
     * @return the list of subnodes (Node[])
     * @throws org.fimalib.calc.formula.FormulaException
     */
    public Node[] getSubNodes() throws FormulaException {
        return this.subNodes;
    }
    
    /**
     * Returns if the given node (including all the subnodes) is a "fixed"
     * number.
     * 
     * @return if node is fixed number (boolean)
     * @throws FormulaException 
     */
    public boolean isNumber() throws FormulaException {
        int numNodes = this.getNodeCount();
        for(int i=0; i<numNodes; i++) {
            if(!this.getNode(i).isNumber()) return false;
        }
        
        return true;
    }
    
    /**
     * Returns if the given node (including all the subnodes) is either a fixed
     * number (see above) or a constant (i.e. not the running variable)
     * 
     * @param parameterName (String) the name of the running variable
     * @return whether the node is constant or not (boolean)
     * @throws FormulaException
     */
    public boolean isConstant(String parameterName) throws FormulaException {
        int numNodes = this.getNodeCount();
        for(int i=0; i<numNodes; i++) {
            if(!this.getNode(i).isConstant(parameterName)) return false;
        }
        
        return true;
    }
    
    /**
     * Optimizes a formula tree by pre-calculating fixed numbers/constant values
     * 
     * @return the optimized variant of the node
     * @throws FormulaException
     * @throws FiMaLibCalcException 
     */
    public Node optimize() throws FormulaException, FiMaLibCalcException {
        if(this.isNumber()) {
            Number number = this.calculate(null);
            Constant constNode = new Constant(number);
            return constNode;
        }
        
        for(int i=0; i<this.nodeCount; i++) {
            Node subNode = this.getNode(i);
            this.setNode(i, subNode.optimize());
        }
        
        return this;
    }
    
    public abstract Number calculate(HashMap<String, Number> parameters) throws FiMaLibCalcException;
    
    public abstract Node derive(String parameterName) throws FormulaException;
    
    public abstract Node integrate(String parameterName) throws FormulaException;
    
    public abstract Node copy();

    public abstract String getName();
    
    public abstract int getLevel();
    
    @Override
    public abstract String toString();
}
