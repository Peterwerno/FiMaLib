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
package org.fimalib.calc.formula.functions;

import java.text.NumberFormat;
import org.fimalib.calc.formula.FormulaException;
import org.fimalib.calc.formula.nodes.Node;
import org.fimalib.calc.formula.Formula;

/**
 * This class is used as the base class for all pre-defined functions.
 * It provides a generic framework for functions taking up multiple parameters
 * 
 * @author Peter Werno
 */
public abstract class Function extends Node {
    String[] parameterNames;
    Node[] parameterNodes;
    
    /**
     * Creates a new instance of Function with number of sub-nodes given
     * 
     * @param numNodes (int) the number of sub-nodes
     */
    public Function(int numNodes) {
        super(numNodes);
        
        this.parameterNames = new String[numNodes];
        this.parameterNodes = new Node[numNodes];
    }
    
    /**
     * creates a new intance of Function
     */
    public Function() {
        super(0);
    }
    
    /**
     * Creates a new instance of Function with the parameter Names and Nodes
     * given.
     * 
     * @param parameterNames (String[]) the parameter names
     * @param parameterNodes (Node[]) the parameter nodes
     * @throws FormulaException 
     */
    public Function(String[] parameterNames, Node[] parameterNodes) throws FormulaException {
        super(parameterNames.length);
        
        if(parameterNames.length != parameterNodes.length) 
            throw new FormulaException("Number of parameter names and nodes do not match");
        
        this.parameterNodes = parameterNodes;
    }
    
    /**
     * Sets a parameter Node
     * 
     * @param num (int) the node number
     * @param node (Node) the node
     */
    public void setParameterNode(int num, Node node) {
        this.parameterNodes[num] = node;
    }
    
    /**
     * Returns a parameter node
     * 
     * @param num (int) the node number
     * @return the node (Node)
     */
    public Node getParameterNode(int num) {
        return this.parameterNodes[num];
    }
    
    /**
     * Optimizes the function node.
     * 
     * @return the optimized node (Node)
     */
    @Override
    public Node optimize() {
        return this;
    }
    
    /**
     * Returns a pre-defined function defined by the fuction name with a given
     * number format.
     * 
     * @param functionName (String) the function name
     * @param format (NumberFormat) the number format
     * @return the function node (Function)
     * @throws FormulaException 
     */
    public static Function getFunction(String functionName, NumberFormat format) throws FormulaException {
        if(functionName.startsWith("if(")) {
            Function ifFunc = new If();
            parseFunction(functionName.substring(2), ifFunc, format);
            return ifFunc;
        }

        if(functionName.startsWith("sum(")) {
            Function sumFunc = new Sum();
            parseFunction(functionName.substring(3), sumFunc, format);
            return sumFunc;
        }

        if(functionName.startsWith("prod(")) {
            Function prodFunc = new Prod();
            parseFunction(functionName.substring(4), prodFunc, format);
            return prodFunc;
        }
            
        return null;
    }
    
    /**
     * Parses a function's parameters
     * 
     * @param functionParameters (String) the string encoded parameters
     * @param function (Function) the function node
     * @throws FormulaException 
     */
    public static void parseFunction(String functionParameters, Function function) throws FormulaException {
        parseFunction(functionParameters, function, NumberFormat.getInstance());
    }
    
    /**
     * Parses a function's parameters with given number formant
     * 
     * @param functionParameters (String) the string encoded parameters
     * @param function (Function) the function node
     * @param format (NumberFormat) the number format
     * @throws FormulaException 
     */
    public static void parseFunction(String functionParameters, Function function, NumberFormat format) throws FormulaException {
        if(functionParameters.startsWith("(") && functionParameters.endsWith(")")) {
            functionParameters = functionParameters.substring(1, functionParameters.length()-1);
        }
        
        int len = functionParameters.length();
        StringBuilder leftstr = new StringBuilder("");
        int brackets = 0;
        int paramCount = 0;
        
        for(int i=0; i<len; i++) {
            char c = functionParameters.charAt(i);
            
            switch (c) {
                case '(':
                case '[':
                case '{':
                    brackets++;
                    leftstr.append(c);
                    break;
                    
                case ')':
                case ']':
                case '}':
                    brackets--;
                    leftstr.append(c);
                    break;
                    
                case ',':
                    if(brackets == 0) {
                        Node paramNode = Formula.parse(leftstr.toString(), format);
                        leftstr = new StringBuilder("");
                        
                        function.setParameterNode(paramCount++, paramNode);
                    }
                    else
                        leftstr.append(c);
                    break;
                    
                default:
                    leftstr.append(c);
                    break;
            }
        }
        
        if(leftstr.length() != 0) {
            Node paramNode = Formula.parse(leftstr.toString(), format);
            function.setParameterNode(paramCount++, paramNode);
        }
        
        if(paramCount < function.getMinimumParameters()) throw new FormulaException("Function " + function.getName() + " needs at least " + function.getMinimumParameters() + " parameters");
    }
    
    /**
     * Abstract method!! Must be implemented by subclasses of Function
     * 
     * Returns the number of parameters that must (at least) be provided
     * 
     * @return the minimumg parameter number (int)
     */
    public abstract int getMinimumParameters();
    
    /**
     * Abstract method!! Must be implemented by subclasses of Function
     * 
     * Returns the maximum number of parameters that can be provided
     * 
     * @return the maximum parameter number (int)
     */
    public abstract int getMaximumParameters();
}
