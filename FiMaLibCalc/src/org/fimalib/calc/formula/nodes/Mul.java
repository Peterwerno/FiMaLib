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

import java.util.HashMap;
import org.fimalib.calc.Double;
import org.fimalib.calc.Number;
import org.fimalib.calc.FiMaLibCalcException;
import org.fimalib.calc.formula.FormulaException;

/**
 * This class implements a calculation/formula node which just multiplies the
 * two sub-nodes
 * 
 * @author Peter Werno
 */
public class Mul extends Node {
    /**
     * Creates a new instance of Mul
     */
    public Mul() {
        super(2);
    }
    
    /**
     * Creates a new instance of Mul with given subnodes
     * 
     * @param left (Node) the left subnode
     * @param right (Node) the right subnode
     */
    public Mul(Node left, Node right) {
        super(2);
        
        this.subNodes[0] = left;
        this.subNodes[1] = right;
    }
    
    /**
     * Calculates the value of the formula node with a given parameter set
     * 
     * @param parameters (HashMap) the parameter(s)
     * @return the result of the calculation
     * @throws FiMaLibCalcException 
     */
    @Override
    public org.fimalib.calc.Number calculate(HashMap<String, org.fimalib.calc.Number> parameters) throws FiMaLibCalcException {
        org.fimalib.calc.Number lVal = this.subNodes[0].calculate(parameters);
        org.fimalib.calc.Number rVal = this.subNodes[1].calculate(parameters);
        
        return lVal.mul(rVal);
    }

    /**
     * Returns the derivative of the node
     * 
     * @param parameterName (String) the variable by with to derive
     * @return the derivative (Node)
     * @throws FormulaException 
     */
    @Override
    public Node derive(String parameterName) throws FormulaException {
        Node lDerived = this.subNodes[0].derive(parameterName);
        Node rDerived = this.subNodes[1].derive(parameterName);
        
        Node mull = new Mul(lDerived, this.subNodes[1].copy());
        Node mulr = new Mul(this.subNodes[0].copy(), rDerived);
        boolean lZero = false;
        boolean rZero = false;
        
        if(lDerived.isConstant(parameterName)) {
            try {
                Number result = lDerived.calculate(null);
                Double zero = new Double(0.0, result.getNumberFormat());
                
                if(result.equals(zero)) lZero = true;
            }
            catch (Exception ex) {
                
            }
        }
        
        if(rDerived.isConstant(parameterName)) {
            try {
                Number result = rDerived.calculate(null);
                Double zero = new Double(0.0, result.getNumberFormat());
                
                if(result.equals(zero)) rZero = true;
            }
            catch (Exception ex) {
                
            }
        }
        
        if(this.subNodes[0].isConstant(parameterName)) {
            try {
                Number result = this.subNodes[0].calculate(null);
                Double zero = new Double(0.0, result.getNumberFormat());
                
                if(result.equals(zero)) lZero = true;
            }
            catch (Exception ex) {
                
            }
        }
        
        if(lZero) return mulr;
        if(rZero) return mull;
        
        Node add = new Add(mull, mulr);
        
        return add;
    }

    /**
     * Returns the integral of the node
     * 
     * @param parameterName (String) the variable by which to integrate
     * @return the integral (Node)
     * @throws FormulaException 
     */
    @Override
    public Node integrate(String parameterName) throws FormulaException {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    /**
     * Optimizes the Add node (i.e. check if there is any addition of zero)
     * 
     * @return
     * @throws FormulaException
     * @throws FiMaLibCalcException 
     */
    @Override
    public Node optimize() throws FormulaException, FiMaLibCalcException {
        if(this.subNodes[0].isNumber()) {
            Number value = this.subNodes[0].calculate(null);
            Double zero = new Double(0.0, value.getNumberFormat());
            Double one = new Double(1.0, value.getNumberFormat());
            
            if(value.equals(zero))
                return new Constant(zero);
            
            if(value.equals(one))
                return this.subNodes[1].optimize();
        }
        if(this.subNodes[1].isNumber()) {
            Number value = this.subNodes[1].calculate(null);
            Double zero = new Double(0.0, value.getNumberFormat());
            Double one = new Double(1.0, value.getNumberFormat());
            
            if(value.equals(zero))
                return new Constant(zero);
            
            if(value.equals(one))
                return this.subNodes[0].optimize();
        }
        
        return super.optimize();
    }
    
    /**
     * Creates a copy of this node
     * 
     * @return the copy (Node)
     */
    @Override
    public Node copy() {
        return new Mul(this.subNodes[0].copy(), this.subNodes[1].copy());
    }

    /**
     * Returns the formula node encoded as a string
     * 
     * @return the encoded node (String)
     */
    @Override
    public String toString() {
        int level0 = this.subNodes[0].getLevel();
        int level1 = this.subNodes[1].getLevel();
        
        StringBuilder retVal = new StringBuilder("");
        if(level0<this.getLevel()) retVal.append("(");
        retVal.append(this.subNodes[0].toString());
        if(level0<this.getLevel()) retVal.append(")");
        retVal.append("*");
        if(level1<this.getLevel()) retVal.append("(");
        retVal.append(this.subNodes[1].toString());
        if(level1<this.getLevel()) retVal.append(")");
        
        return retVal.toString();
    }

    /**
     * Returns the name of the formula node (class)
     * 
     * @return the name of the class (String)
     */
    @Override
    public String getName() {
        return "Mul";
    }

    /**
     * Returns the level of the node
     * 
     * @return the level (int)
     */
    @Override
    public int getLevel() {
        return Node.LEVEL_MULTIPLICATION;
    }
}
