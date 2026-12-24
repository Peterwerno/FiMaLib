
  <xs:element name="simulation" substitutionGroup="statement">
    <xs:complexType>
      <xs:sequence>
        <xs:choice maxOccurs="unbounded">
          <xs:element name="schedule">
            <xs:complexType>
              <xs:attribute name="name" type="name" use="required"/>
              <xs:attribute name="every" type="formula" use="required"/>
            </xs:complexType>
          </xs:element>
          <xs:element name="normal" type="random"/>
          <xs:element name="uniform" type="random"/>
          <xs:element name="state">
            <xs:complexType>
              <xs:attribute name="name" type="name" use="required"/>
              <xs:attribute name="start" type="formula" use="required"/>
            </xs:complexType>
          </xs:element>
        </xs:choice>
        <xs:element name="timestep" type="commands"/>
        <xs:element name="result" maxOccurs="unbounded">
          <xs:complexType>
            <xs:attribute name="name" type="name" use="required"/>
            <xs:attribute name="value" type="formula" use="required"/>
          </xs:complexType>
        </xs:element>
        <xs:choice maxOccurs="unbounded">
          <xs:element name="mean">
            <xs:complexType>
              <xs:attribute name="of" type="name" use="required"/>
              <xs:attribute name="into" type="name" use="required"/>
              <xs:attribute name="error" type="name"/>
            </xs:complexType>
          </xs:element>
          <xs:element name="quantile">
            <xs:complexType>
              <xs:attribute name="of" type="name" use="required"/>
              <xs:attribute name="level" type="formula" use="required"/>
              <xs:attribute name="into" type="name" use="required"/>
            </xs:complexType>
          </xs:element>
        </xs:choice>
      </xs:sequence>
      <xs:attribute name="paths" type="formula" use="required"/>
      <xs:attribute name="seed" type="formula" use="required"/>
      <xs:attribute name="years" type="formula" use="required"/>
      <xs:attribute name="steps" type="formula" use="required"/>
    </xs:complexType>
  </xs:element>

  <xs:complexType name="random">
    <xs:attribute name="name" type="name" use="required"/>
  </xs:complexType>

  <xs:element name="next" substitutionGroup="statement">
    <xs:complexType>
      <xs:attribute name="name" type="name" use="required"/>
      <xs:attribute name="value" type="formula" use="required"/>
    </xs:complexType>
  </xs:element>
