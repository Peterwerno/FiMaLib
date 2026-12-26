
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
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="yield" type="formula"/>
      <xs:attribute name="curve" type="formula"/>
      <xs:attribute name="spread" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="settlement" type="name"/>
      <xs:attribute name="accrued" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="bondSpread" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="price" type="formula" use="required"/>
      <xs:attribute name="curve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="settlement" type="name"/>
      <xs:attribute name="accrued" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="curve" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="maxAge" type="formula"/>
      <xs:attribute name="name" type="name"/>
      <xs:attribute name="currency" type="name"/>
      <xs:attribute name="kind" type="name"/>
      <xs:attribute name="compounding" type="name"/>
      <xs:attribute name="date" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="zeroRate" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="term" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="compounding" type="formula"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="maxAge" type="formula"/>
      <xs:attribute name="date" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="forwardRate" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="start" type="formula" use="required"/>
      <xs:attribute name="term" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="compounding" type="formula"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="maxAge" type="formula"/>
      <xs:attribute name="date" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="parRate" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="term" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="maxAge" type="formula"/>
      <xs:attribute name="date" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="discountFactor" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="to" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="maxAge" type="formula"/>
      <xs:attribute name="date" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="adjustedQuotes" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="from" type="formula" use="required"/>
      <xs:attribute name="dates" type="name" use="required"/>
      <xs:attribute name="values" type="name" use="required"/>
      <xs:attribute name="to" type="formula"/>
      <xs:attribute name="returns" type="formula"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="priceType" type="formula"/>
      <xs:attribute name="closing" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="eventSource" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="volatility" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="from" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="to" type="formula"/>
      <xs:attribute name="returns" type="formula"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="priceType" type="formula"/>
      <xs:attribute name="closing" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="eventSource" type="formula"/>
      <xs:attribute name="period" type="formula"/>
      <xs:attribute name="periodsPerYear" type="formula"/>
      <xs:attribute name="observations" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="correlation" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="with" type="formula" use="required"/>
      <xs:attribute name="from" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="to" type="formula"/>
      <xs:attribute name="returns" type="formula"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="priceType" type="formula"/>
      <xs:attribute name="closing" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="eventSource" type="formula"/>
      <xs:attribute name="withSource" type="formula"/>
      <xs:attribute name="period" type="formula"/>
      <xs:attribute name="periodsPerYear" type="formula"/>
      <xs:attribute name="observations" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="beta" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="market" type="formula" use="required"/>
      <xs:attribute name="from" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="to" type="formula"/>
      <xs:attribute name="returns" type="formula"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="priceType" type="formula"/>
      <xs:attribute name="closing" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="eventSource" type="formula"/>
      <xs:attribute name="marketSource" type="formula"/>
      <xs:attribute name="period" type="formula"/>
      <xs:attribute name="periodsPerYear" type="formula"/>
      <xs:attribute name="riskFree" type="formula"/>
      <xs:attribute name="error" type="name"/>
      <xs:attribute name="alpha" type="name"/>
      <xs:attribute name="alphaError" type="name"/>
      <xs:attribute name="rSquared" type="name"/>
      <xs:attribute name="observations" type="name"/>
    </xs:complexType>
  </xs:element>
