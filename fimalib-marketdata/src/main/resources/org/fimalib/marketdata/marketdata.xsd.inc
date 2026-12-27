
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
      <xs:attribute name="kind" type="formula"/>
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
      <xs:attribute name="sourceName" type="name"/>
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
      <xs:attribute name="inflation" type="formula"/>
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
      <xs:attribute name="inflation" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="indexRatio" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="date" type="formula"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="referenceIndex" type="name"/>
      <xs:attribute name="sourceName" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="breakevenInflation" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="price" type="formula" use="required"/>
      <xs:attribute name="curve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="lastMonth" type="name"/>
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
      <xs:attribute name="sourceName" type="name"/>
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

  <xs:element name="swapCurve" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="terms" type="formula" use="required"/>
      <xs:attribute name="rates" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="discountCurve" type="formula"/>
      <xs:attribute name="fixing" type="formula"/>
      <xs:attribute name="fraStarts" type="formula"/>
      <xs:attribute name="fraRates" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="swapRate" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="discountCurve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="start" type="formula"/>
      <xs:attribute name="term" type="formula"/>
      <xs:attribute name="end" type="formula"/>
      <xs:attribute name="forwardCurve" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
      <xs:attribute name="startDate" type="name"/>
      <xs:attribute name="endDate" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="swapValue" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="start" type="formula" use="required"/>
      <xs:attribute name="end" type="formula" use="required"/>
      <xs:attribute name="rate" type="formula" use="required"/>
      <xs:attribute name="notional" type="formula" use="required"/>
      <xs:attribute name="payFixed" type="formula" use="required"/>
      <xs:attribute name="discountCurve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="spread" type="formula"/>
      <xs:attribute name="forwardCurve" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
      <xs:attribute name="parRate" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="fraValue" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="start" type="formula" use="required"/>
      <xs:attribute name="rate" type="formula" use="required"/>
      <xs:attribute name="notional" type="formula" use="required"/>
      <xs:attribute name="payFixed" type="formula" use="required"/>
      <xs:attribute name="discountCurve" type="formula" use="required"/>
      <xs:attribute name="forwardCurve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
      <xs:attribute name="parRate" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="floaterPrice" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="start" type="formula" use="required"/>
      <xs:attribute name="maturity" type="formula" use="required"/>
      <xs:attribute name="settlement" type="formula" use="required"/>
      <xs:attribute name="discountCurve" type="formula" use="required"/>
      <xs:attribute name="forwardCurve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="spread" type="formula"/>
      <xs:attribute name="margin" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
      <xs:attribute name="accrued" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="floaterSpread" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="start" type="formula" use="required"/>
      <xs:attribute name="maturity" type="formula" use="required"/>
      <xs:attribute name="settlement" type="formula" use="required"/>
      <xs:attribute name="discountCurve" type="formula" use="required"/>
      <xs:attribute name="forwardCurve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="price" type="formula" use="required"/>
      <xs:attribute name="margin" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
      <xs:attribute name="accrued" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="optionValue" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="type" type="formula" use="required"/>
      <xs:attribute name="style" type="formula" use="required"/>
      <xs:attribute name="spot" type="formula" use="required"/>
      <xs:attribute name="strike" type="formula" use="required"/>
      <xs:attribute name="expiry" type="formula" use="required"/>
      <xs:attribute name="volatility" type="formula" use="required"/>
      <xs:attribute name="curve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="dividendYield" type="formula"/>
      <xs:attribute name="dividendDates" type="formula"/>
      <xs:attribute name="dividends" type="formula"/>
      <xs:attribute name="delta" type="name"/>
      <xs:attribute name="gamma" type="name"/>
      <xs:attribute name="vega" type="name"/>
      <xs:attribute name="theta" type="name"/>
      <xs:attribute name="rho" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="optionVolatility" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="type" type="formula" use="required"/>
      <xs:attribute name="style" type="formula" use="required"/>
      <xs:attribute name="spot" type="formula" use="required"/>
      <xs:attribute name="strike" type="formula" use="required"/>
      <xs:attribute name="expiry" type="formula" use="required"/>
      <xs:attribute name="price" type="formula" use="required"/>
      <xs:attribute name="curve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="dividendYield" type="formula"/>
      <xs:attribute name="dividendDates" type="formula"/>
      <xs:attribute name="dividends" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="futureOptionValue" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="type" type="formula" use="required"/>
      <xs:attribute name="style" type="formula" use="required"/>
      <xs:attribute name="premium" type="formula" use="required"/>
      <xs:attribute name="futurePrice" type="formula" use="required"/>
      <xs:attribute name="strike" type="formula" use="required"/>
      <xs:attribute name="expiry" type="formula" use="required"/>
      <xs:attribute name="volatility" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="curve" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="delta" type="name"/>
      <xs:attribute name="gamma" type="name"/>
      <xs:attribute name="vega" type="name"/>
      <xs:attribute name="theta" type="name"/>
      <xs:attribute name="rho" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="futureOptionVolatility" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="type" type="formula" use="required"/>
      <xs:attribute name="style" type="formula" use="required"/>
      <xs:attribute name="premium" type="formula" use="required"/>
      <xs:attribute name="futurePrice" type="formula" use="required"/>
      <xs:attribute name="strike" type="formula" use="required"/>
      <xs:attribute name="expiry" type="formula" use="required"/>
      <xs:attribute name="price" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="curve" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="capValue" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="type" type="formula" use="required"/>
      <xs:attribute name="start" type="formula" use="required"/>
      <xs:attribute name="end" type="formula" use="required"/>
      <xs:attribute name="strike" type="formula" use="required"/>
      <xs:attribute name="notional" type="formula" use="required"/>
      <xs:attribute name="volatility" type="formula" use="required"/>
      <xs:attribute name="volatilityType" type="formula" use="required"/>
      <xs:attribute name="discountCurve" type="formula" use="required"/>
      <xs:attribute name="forwardCurve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="shift" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
      <xs:attribute name="delta" type="name"/>
      <xs:attribute name="gamma" type="name"/>
      <xs:attribute name="vega" type="name"/>
      <xs:attribute name="theta" type="name"/>
      <xs:attribute name="rho" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="capVolatility" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="type" type="formula" use="required"/>
      <xs:attribute name="start" type="formula" use="required"/>
      <xs:attribute name="end" type="formula" use="required"/>
      <xs:attribute name="strike" type="formula" use="required"/>
      <xs:attribute name="notional" type="formula" use="required"/>
      <xs:attribute name="value" type="formula" use="required"/>
      <xs:attribute name="volatilityType" type="formula" use="required"/>
      <xs:attribute name="discountCurve" type="formula" use="required"/>
      <xs:attribute name="forwardCurve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="shift" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="swaptionValue" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="expiry" type="formula" use="required"/>
      <xs:attribute name="strike" type="formula" use="required"/>
      <xs:attribute name="notional" type="formula" use="required"/>
      <xs:attribute name="payFixed" type="formula" use="required"/>
      <xs:attribute name="volatility" type="formula" use="required"/>
      <xs:attribute name="volatilityType" type="formula" use="required"/>
      <xs:attribute name="discountCurve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="start" type="formula"/>
      <xs:attribute name="term" type="formula"/>
      <xs:attribute name="end" type="formula"/>
      <xs:attribute name="shift" type="formula"/>
      <xs:attribute name="forwardCurve" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
      <xs:attribute name="forwardRate" type="name"/>
      <xs:attribute name="delta" type="name"/>
      <xs:attribute name="gamma" type="name"/>
      <xs:attribute name="vega" type="name"/>
      <xs:attribute name="theta" type="name"/>
      <xs:attribute name="rho" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="swaptionVolatility" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="convention" type="formula" use="required"/>
      <xs:attribute name="expiry" type="formula" use="required"/>
      <xs:attribute name="strike" type="formula" use="required"/>
      <xs:attribute name="notional" type="formula" use="required"/>
      <xs:attribute name="payFixed" type="formula" use="required"/>
      <xs:attribute name="value" type="formula" use="required"/>
      <xs:attribute name="volatilityType" type="formula" use="required"/>
      <xs:attribute name="discountCurve" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="start" type="formula"/>
      <xs:attribute name="term" type="formula"/>
      <xs:attribute name="end" type="formula"/>
      <xs:attribute name="shift" type="formula"/>
      <xs:attribute name="forwardCurve" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
      <xs:attribute name="forwardRate" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="conversionFactor" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="delivery" type="formula" use="required"/>
      <xs:attribute name="method" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="notionalCoupon" type="formula"/>
      <xs:attribute name="source" type="formula"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="cheapestToDeliver" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="bonds" type="formula" use="required"/>
      <xs:attribute name="prices" type="formula" use="required"/>
      <xs:attribute name="delivery" type="formula" use="required"/>
      <xs:attribute name="method" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="futurePrice" type="formula"/>
      <xs:attribute name="repoRate" type="formula"/>
      <xs:attribute name="notionalCoupon" type="formula"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="factor" type="name"/>
      <xs:attribute name="impliedRepo" type="name"/>
      <xs:attribute name="grossBasis" type="name"/>
      <xs:attribute name="fairPrice" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="portfolio" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="name" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="currency" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="positions" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="instruments" type="name"/>
      <xs:attribute name="names" type="name"/>
      <xs:attribute name="kinds" type="name"/>
      <xs:attribute name="quantities" type="name"/>
      <xs:attribute name="currencies" type="name"/>
    </xs:complexType>
  </xs:element>

  <xs:element name="portfolioValue" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="of" type="formula" use="required"/>
      <xs:attribute name="into" type="name" use="required"/>
      <xs:attribute name="source" type="formula"/>
      <xs:attribute name="priceType" type="formula"/>
      <xs:attribute name="closing" type="formula"/>
      <xs:attribute name="quality" type="formula"/>
      <xs:attribute name="selection" type="formula"/>
      <xs:attribute name="maxAge" type="formula"/>
      <xs:attribute name="eventSource" type="formula"/>
      <xs:attribute name="exchangeCurrencies" type="formula"/>
      <xs:attribute name="exchangeRates" type="formula"/>
      <xs:attribute name="discountCurve" type="formula"/>
      <xs:attribute name="curveSource" type="formula"/>
      <xs:attribute name="curveQuality" type="formula"/>
      <xs:attribute name="curveMaxAge" type="formula"/>
      <xs:attribute name="conventions" type="formula"/>
      <xs:attribute name="forwardCurves" type="formula"/>
      <xs:attribute name="floaterSpread" type="formula"/>
      <xs:attribute name="fixingRates" type="formula"/>
      <xs:attribute name="fixingDates" type="formula"/>
      <xs:attribute name="fixings" type="formula"/>
      <xs:attribute name="fixingSource" type="formula"/>
      <xs:attribute name="volatilityOf" type="formula"/>
      <xs:attribute name="volatilities" type="formula"/>
      <xs:attribute name="volatilityTypes" type="formula"/>
      <xs:attribute name="shifts" type="formula"/>
      <xs:attribute name="optionCurves" type="formula"/>
      <xs:attribute name="dividendInstruments" type="formula"/>
      <xs:attribute name="dividendDates" type="formula"/>
      <xs:attribute name="dividends" type="formula"/>
      <xs:attribute name="yieldInstruments" type="formula"/>
      <xs:attribute name="dividendYields" type="formula"/>
      <xs:attribute name="instruments" type="name"/>
      <xs:attribute name="names" type="name"/>
      <xs:attribute name="kinds" type="name"/>
      <xs:attribute name="quantities" type="name"/>
      <xs:attribute name="prices" type="name"/>
      <xs:attribute name="priceDates" type="name"/>
      <xs:attribute name="accrued" type="name"/>
      <xs:attribute name="due" type="name"/>
      <xs:attribute name="values" type="name"/>
      <xs:attribute name="currencies" type="name"/>
      <xs:attribute name="baseValues" type="name"/>
      <xs:attribute name="deltas" type="name"/>
      <xs:attribute name="gammas" type="name"/>
      <xs:attribute name="vegas" type="name"/>
      <xs:attribute name="thetas" type="name"/>
      <xs:attribute name="rhos" type="name"/>
      <xs:attribute name="messages" type="name"/>
    </xs:complexType>
  </xs:element>
