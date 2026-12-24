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
package org.fimalib.calc;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * The class BigNumber implements a base-10 implementation of a number that 
 * can become extremely long.
 * 
 * @author Peter Werno
 */
public class BigNumber extends Number {
    boolean rNegative;
    String decimalPoint;
    String rValue;
    String rDecimal;
    
    public BigNumber() {
        super();
        
        this.rNegative = false;
        
        String dp = format.format(1.1);
        this.decimalPoint = dp.substring(1,2);
        
        this.rValue = "0";
        this.rDecimal = "";
    }
    
    public BigNumber(NumberFormat format) {
        super(format);
        
        this.rNegative = false;
        
        String dp = format.format(1.1);
        this.decimalPoint = dp.substring(1,2);
        
        this.rValue = "0";
        this.rDecimal = "";
    }
    
    public BigNumber(String value) {
        super();
        
        String dp = format.format(1.1);
        this.decimalPoint = dp.substring(1,2);
        
        if(value.startsWith("-")) {
            this.rNegative = true;
            value = value.substring(1);
        }
        
        int pos = value.indexOf(this.decimalPoint);
        
        if(pos >= 0) {
            this.rValue = killLeadingZeros(parseNumbers(value.substring(0, pos)));
            this.rDecimal = killTrailingZeros(parseNumbers(value.substring(pos+1)));
        }
        else {
            this.rValue = killLeadingZeros(parseNumbers(value));
            this.rDecimal = "";
        }
    }
    
    public BigNumber(String value, NumberFormat format) {
        super(format);
        
        String dp = format.format(1.1);
        this.decimalPoint = dp.substring(1,2);
        
        if(value.startsWith("-")) {
            this.rNegative = true;
            value = value.substring(1);
        }
        
        int pos = value.indexOf(this.decimalPoint);
        
        if(pos >= 0) {
            this.rValue = killLeadingZeros(parseNumbers(value.substring(0, pos)));
            this.rDecimal = killTrailingZeros(parseNumbers(value.substring(pos+1)));
        }
        else {
            this.rValue = killLeadingZeros(parseNumbers(value));
            this.rDecimal = "";
        }
    }
    
    // TODO: Add constructors for imaginary parts
    
    private BigNumber(boolean rNegative, String rValue, String rDecimal, NumberFormat format) {
        super(format);
        
        this.rNegative = rNegative;
        this.rValue = rValue;
        this.rDecimal = rDecimal;
        
        String dp = format.format(1.1);
        this.decimalPoint = dp.substring(1,2);
    }
    
    final String parseNumbers(String input) {
        StringBuilder retVal = new StringBuilder();
        int len = input.length();
        
        for(int i=0; i<len; i++) {
            char c = input.charAt(i);
            if((c>='0') && (c<='9'))
                retVal.append(c);
        }
        
        return retVal.toString();
    }
    
    final String killLeadingZeros(String input) {
        while((input.length() > 0) && (input.startsWith("0")))
            input = input.substring(1);
        
        return input;
    }
    
    final String killTrailingZeros(String input) {
        while((input.length() > 0) && (input.endsWith("0")))
            input = input.substring(0, input.length()-1);
        
        return input;
    }
    
    public String toString() {
        StringBuilder retVal = new StringBuilder("");
        
        if(this.rNegative)
            retVal.append("-");
        retVal.append(this.rValue);
        if(!this.rDecimal.equals("")) {
            retVal.append(this.decimalPoint);
            retVal.append(this.rDecimal);
        }
        
        return retVal.toString();
    }
    
    private void setRealNegative(boolean rNegative) {
        this.rNegative = rNegative;
    }
    
    public boolean isRealNegative() {
        return this.rNegative;
    }
    
    private void setRealValue(String rValue) {
        this.rValue = rValue;
    }
    
    public String getRealValue() {
        return this.rValue;
    }
    
    private void setRealDecimal(String rDecimal) {
        this.rDecimal = rDecimal;
    }
    
    public String getRealDecimal() {
        return this.rDecimal;
    }

    @Override
    public Number copy() {
        return new BigNumber(this.rNegative, this.rValue, this.rDecimal, this.format);
    }

    @Override
    public double getValue() {
        int len = this.rValue.length();
        double retVal = 0.0;
        double retDecimal = 0.0;
        
        for(int i=0; i<len; i++) {
            char c = this.rValue.charAt(i);
            
            retVal *= 10.0;
            retVal += (double)(c-'0');
        }
        
        len = this.rDecimal.length();
        for(int i=len-1; i>=0; i--) {
            char c = this.rDecimal.charAt(i);
            
            retDecimal += (double)(c-'0');
            retDecimal /= 10.0;
        }
        
        return (retVal + retDecimal)*(this.rNegative?-1.0:1.0);
    }

    @Override
    public boolean equals(Number otherNumber) {
        if(otherNumber instanceof BigNumber) {
            BigNumber other = (BigNumber)otherNumber;
            return (this.rNegative==other.isRealNegative()) && this.rValue.equals(other.getRealValue()) && this.rDecimal.equals(other.getRealDecimal()); 
        }
        else {
            String other = this.format.format(otherNumber.getValue());
            
        }
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public int compareTo(Number otherNumber) {
        if(otherNumber instanceof BigNumber) {
            BigNumber other = (BigNumber)otherNumber;
            
            boolean otherNegative = other.isRealNegative();
            String otherValue = other.getRealValue();
            String otherDecimal = other.getRealDecimal();
            
            if(this.rNegative && otherNegative) {
                if(this.rValue.length() > otherValue.length()) return -1;
                if(this.rValue.length() < otherValue.length()) return 1;

                int result = this.rValue.compareTo(otherValue);

                if(result < 0) return 1;
                if(result > 0) return -1;

                result = this.rDecimal.compareTo(otherDecimal);
                if(result < 0) return 1;
                if(result > 0) return -1;

                return 0;
            }
            else if(this.rNegative != otherNegative) {
                if(this.rValue.equals("0") && otherValue.equals("0") && this.rDecimal.equals("") && otherDecimal.equals(""))
                    return 0;
                
                if(this.rNegative) return -1;
                return 1;
            }
            else {
                if(this.rValue.length() > otherValue.length()) return 1;
                if(this.rValue.length() < otherValue.length()) return -1;

                int result = this.rValue.compareTo(otherValue);

                if(result < 0) return -1;
                if(result > 0) return 1;

                result = this.rDecimal.compareTo(otherDecimal);
                if(result < 0) return -1;
                if(result > 0) return 1;

                return 0;
            }
        }
        else {
            double otherValue = otherNumber.getValue();
            double thisValue = this.getValue();
            
            if(thisValue > otherValue) return 1;
            if(thisValue < otherValue) return -1;
            return 0;
            
        }
    }

    public BigNumber add(BigNumber otherNumber, boolean returnNewNumber) {
        String otherValue = otherNumber.getRealValue();
        String thisValue = this.rValue;
        String otherDecimal = otherNumber.getRealDecimal();
        String thisDecimal  = this.rDecimal;
        
        if(this.rNegative != otherNumber.isRealNegative()) {
            if(this.rNegative) {
                this.rNegative = false;
                BigNumber retVal = otherNumber.sub(this, true);
                this.rNegative = true;
                
                if(returnNewNumber) return retVal;
                
                this.rValue = retVal.getRealValue();
                this.rDecimal = retVal.getRealDecimal();
                this.rNegative = retVal.isRealNegative();
                
                return this;
            }
            
            if(otherNumber.isRealNegative()) {
                otherNumber.setRealNegative(false);
                BigNumber retVal = this.sub(otherNumber, returnNewNumber);
                otherNumber.setRealNegative(true);
                
                return retVal;
            }
        }
        
        while(otherDecimal.length() > thisDecimal.length()) 
            thisDecimal = thisDecimal + "0";
        
        while(thisDecimal.length() > otherDecimal.length())
            otherDecimal = otherDecimal + "0";
        
        while(otherValue.length() > thisValue.length())
            thisValue = "0" + thisValue;
        
        while(thisValue.length() > otherValue.length())
            otherValue = "0" + otherValue;
        
        StringBuilder newDecimal = new StringBuilder("");
        StringBuilder newValue = new StringBuilder("");
        
        char carry = '0';
        for(int i=otherDecimal.length()-1; i>=0; i--) {
            char thisChar = thisDecimal.charAt(i);
            char otherChar = otherDecimal.charAt(i);
            
            char newChar = (char) (thisChar + (otherChar - '0') + (carry - '0'));
            if(newChar > '9') {
                newChar = (char)(newChar - 10);
                carry = '1';
            }
            else {
                carry = '0';
            }
            newDecimal.insert(0, newChar);
        }
        
        for(int i=otherValue.length()-1; i>=0; i--) {
            char thisChar = thisValue.charAt(i);
            char otherChar = otherValue.charAt(i);
            
            char newChar = (char) (thisChar + (otherChar - '0') + (carry - '0'));
            if(newChar > '9') {
                newChar = (char)(newChar - 10);
                carry = '1';
            }
            else {
                carry = '0';
            }
            newValue.insert(0, newChar);
        }
        if(carry != '0') 
            newValue.insert(0, carry);
        
        String nValue = this.killLeadingZeros(newValue.toString());
        String nDecimal = this.killTrailingZeros(newDecimal.toString());
        
        return new BigNumber(this.rNegative, nValue, nDecimal, this.format);
    }
    
    public BigNumber add(BigNumber otherNumber) {
        return add(otherNumber, true);
    }
    
    @Override
    public Number add(Number otherNumber, boolean returnNewNumber) {
        if(otherNumber instanceof BigNumber) {
            BigNumber other = (BigNumber)otherNumber;
        }
        
        
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    public BigNumber sub(BigNumber otherNumber, boolean returnNewNumber) {
        if(this.rNegative != otherNumber.isRealNegative()) {
            if(this.rNegative) {
                this.rNegative = false;
                BigNumber retVal = otherNumber.add(this, true);
                this.rNegative = true;
                retVal.setRealNegative(true);
                
                if(returnNewNumber) return retVal;
                
                this.rValue = retVal.getRealValue();
                this.rDecimal = retVal.getRealDecimal();
                this.rNegative = retVal.isRealNegative();
                
                return this;
            }
            
            if(otherNumber.isRealNegative()) {
                otherNumber.setRealNegative(false);
                BigNumber retVal = this.add(otherNumber, returnNewNumber);
                otherNumber.setRealNegative(true);
                
                return retVal;
            }
        }
        
        int compResult = this.compareTo(otherNumber);
        
        if(compResult == 0) {
            if(returnNewNumber) 
                return new BigNumber(false, "0", "", this.format);
            
            this.rNegative = false;
            this.rValue = "0";
            this.rDecimal = "";
            
            return this;
        }
        
        String thisValue = this.rValue;
        String thisDecimal = this.rDecimal;
        String otherValue = otherNumber.getRealValue();
        String otherDecimal = otherNumber.getRealDecimal();
        
        if(compResult < 0) {
            otherValue = this.rValue;
            otherDecimal = this.rDecimal;
            thisValue = otherNumber.getRealValue();
            thisDecimal = otherNumber.getRealDecimal();
        }
        
        char carry = '0';
        StringBuilder newDecimal = new StringBuilder("");
        
        while(thisDecimal.length() > otherDecimal.length())
            otherDecimal = otherDecimal + "0";
        
        while(thisDecimal.length() < otherDecimal.length())
            thisDecimal = thisDecimal + "0";
        
        for(int i=thisDecimal.length()-1; i>=0; i--) {
            char cThis = thisDecimal.charAt(i);
            char cOther = otherDecimal.charAt(i);
            
            char cResult = (char)(cThis - (cOther - '0') - (carry - '0'));
            
            if(cResult < '0') {
                carry = '1';
                cResult += 10;
            }
            else
                carry = '0';
            
            newDecimal.insert(0, cResult);
        }
        
        while(thisValue.length() > otherValue.length())
            otherValue = "0" + otherValue;
        
        while(thisValue.length() < otherValue.length()) 
            thisValue = "0" + thisValue;
        
        StringBuilder newValue = new StringBuilder("");
        
        for(int i=thisValue.length()-1; i>=0; i--) {
            char cThis = thisValue.charAt(i);
            char cOther = otherValue.charAt(i);
            
            char cResult = (char)(cThis - (cOther - '0') - (carry - '0'));
            
            if(cResult < '0') {
                carry = '1';
                cResult += 10;
            }
            else
                carry = '0';
            
            newValue.insert(0, cResult);
        }
        
        String sNewValue = this.killLeadingZeros(newValue.toString());
        String sNewDecimal = this.killTrailingZeros(newDecimal.toString());
        
        if(returnNewNumber) {
            if(compResult >= 0) {
                return new BigNumber(false, sNewValue, sNewDecimal, this.format);
            }
            else {
                return new BigNumber(true, sNewValue, sNewDecimal, this.format);
            }
        }
        
        if(compResult >= 0)
            this.rNegative = false;
        else
            this.rNegative = true;
        
        this.rValue = sNewValue;
        this.rDecimal = sNewDecimal;
        
        return this;
    }
    
    public BigNumber sub(BigNumber otherNumber) {
        return sub(otherNumber, true);
    }
    
    @Override
    public Number sub(Number otherNumber, boolean returnNewNumber) {
        if(otherNumber instanceof BigNumber) {
            BigNumber other = (BigNumber)otherNumber;
            return this.sub(other, returnNewNumber);
        }
        
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    public BigNumber mul(BigNumber otherNumber, boolean returnNewNumber) {
        String allThis = this.rValue + this.rDecimal;
        String allOther = otherNumber.getRealValue() + otherNumber.getRealDecimal();
        
        String[] allNews = new String[allOther.length()];
        
        for(int i=allOther.length()-1; i>=0; i--) {
            allNews[i] = "";
            char multiplyer = allOther.charAt(i);
            char carry = '0';
            for(int j=allThis.length()-1; j>=0; j--) {
                char factor = allThis.charAt(j);
                
                char result = (char)((multiplyer - '0') * (factor - '0') + '0');
                result += carry - '0';
                
                carry = '0';
                
                while(result > '9') {
                    result -= 10;
                    carry++;
                }
                allNews[i] = result + allNews[i];
            }
            if(carry != '0')
                allNews[i] = carry + allNews[i];
        }
        
        // now sum up:
        long sumDigit = 0L;
        // TODO: code this
        return null;
    }
    
    public BigNumber mul(BigNumber otherNumber) {
        return mul(otherNumber, true);
    }
    
    @Override
    public Number mul(Number otherNumber, boolean returnNewNumber) {
        if(otherNumber instanceof BigNumber) {
            BigNumber other = (BigNumber)otherNumber;
            return this.mul(other, returnNewNumber);
        }
        
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number div(Number otherNumber, boolean returnNewNumber) throws FiMaLibDivisionByZeroException {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number pow(Number otherNumber, boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number abs(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number sgn(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number sqrt(boolean returnNewNumber) throws FiMaLibUndefinedException {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number exp(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number ln(boolean returnNewNumber) throws FiMaLibUndefinedException {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number log(boolean returnNewNumber) throws FiMaLibUndefinedException {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number sin(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number cos(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number tan(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number cot(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number sec(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number csc(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arcsin(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arccos(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arctan(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arccot(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arcsec(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arccsc(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number sinh(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number cosh(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number tanh(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number coth(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number sech(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number csch(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arcsinh(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arccosh(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arctanh(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arccoth(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arcsech(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }

    @Override
    public Number arccsch(boolean returnNewNumber) {
        throw new UnsupportedOperationException("Not supported yet."); //To change body of generated methods, choose Tools | Templates.
    }
    
    public static void main(String[] args) throws Exception {
        NumberFormat nf = NumberFormat.getInstance(Locale.US);
        BigNumber bn1 = new BigNumber("123.00456000", nf);
        BigNumber bn2 = new BigNumber("99.999", nf);
        BigNumber bn3 = bn1.sub(bn2);
        //BigNumber bn4 = bn1.mul(bn2);
        
        
        System.out.println("value 1: " + bn1);
        System.out.println("double : " + bn1.getValue());
        System.out.println("value 2: " + bn2);
        System.out.println("double : " + bn2.getValue());
        System.out.println("result : " + bn3);
        System.out.println("double : " + bn3.getValue());
//        System.out.println("result mul: " + bn4);
//        System.out.println("double    : " + bn4.getValue());
        System.out.println("Correct: " + (123.00456*99.999));
        System.out.println("Correct: " + (123.00456-99.999));
    }
}
