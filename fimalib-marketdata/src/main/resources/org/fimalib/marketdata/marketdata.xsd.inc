
  <xs:element name="marketdata" substitutionGroup="statement">
    <xs:complexType>
      <xs:complexContent>
        <xs:extension base="commands">
          <xs:attribute name="tradeDate" type="formula" use="required"/>
          <xs:attribute name="knownAt" type="formula"/>
        </xs:extension>
      </xs:complexContent>
    </xs:complexType>
  </xs:element>

  <!-- The following commands are only allowed inside of marketdata -->

  <xs:element name="instrument" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="code" type="formula"/>
      <xs:attribute name="name" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="bonds" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="country" type="formula"/>
      <xs:attribute name="currency" type="formula"/>
      <xs:attribute name="maturityFrom" type="formula"/>
      <xs:attribute name="maturityTo" type="formula"/>
      <xs:attribute name="source" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="bond" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="name" type="name"/>
      <xs:attribute name="currency" type="name"/>
      <xs:attribute name="coupon" type="name"/>
      <xs:attribute name="start" type="name"/>
      <xs:attribute name="maturity" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="quote" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="priceType" type="formula"/>
      <xs:attribute name="closing" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="selection" type="formula"/>
      <xs:attribute name="measure" type="formula"/>
      <xs:attribute name="quotation" type="formula"/>
      <xs:attribute name="frequency" type="formula"/>
      <xs:attribute name="venue" type="formula"/>
      <xs:attribute name="maxAge" type="formula"/>
      <xs:attribute name="date" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="quotes" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="from" type="formula" use="required"/>
      <xs:attribute name="dates" type="name" use="required"/>
      <xs:attribute name="values" type="name" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="priceType" type="formula"/>
      <xs:attribute name="closing" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="selection" type="formula"/>
      <xs:attribute name="measure" type="formula"/>
      <xs:attribute name="quotation" type="formula"/>
      <xs:attribute name="frequency" type="formula"/>
      <xs:attribute name="venue" type="formula"/>
      <xs:attribute name="to" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="bondYield" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="price" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="settlement" type="name"/>
      <xs:attribute name="accrued" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="bondPrice" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="yield" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="settlement" type="name"/>
      <xs:attribute name="accrued" type="name"/>
    </xs:complexType>
  </xs:element>
