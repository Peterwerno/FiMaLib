# FiMaLib script language

A script is an XML document that is checked completely before it runs. The language has variables, lists, conditions, loops, functions, procedures and error handling. Tasks such as Monte Carlo simulations are building blocks on top of it.

```java
ScriptEngine engine = ScriptEngine.builder().add(new SimulationBlock()).build();
Script script = engine.compile(source);
ScriptResult result = script.run(Map.of("rate", 0.03));
double price = result.getDouble("price");
```

`result.sources()` lists the sources of the data that the script has read with name, address and credit line. It is empty if no building block reads data. In Java, a building block names a source with `ScriptRun.addSource`.

A complete example is [floater.xml](../fimalib-simulation/src/test/resources/org/fimalib/simulation/floater.xml), a floating rate note with a minimum and maximum coupon. `ScriptEngine.getSchema()` returns the XML schema for editors.

## Commands

| Element | Meaning |
| --- | --- |
| `<variable name type value>` | Defines a variable: `double`, `int`, `boolean`, `string`, `date` or a list of them, such as `double[]`. With `input="true"` the caller can set it |
| `<assign name value>` | Changes a variable. With `index` it changes one element of a list |
| `<append name value>` | Adds an element at the end of a list |
| `<function name args value>` | Defines a formula with arguments. It can use functions defined before it, but not itself |
| `<if test>` with `<then>`, `<else>` | Condition |
| `<switch value>` with `<case value>`, `<default>` | Selection, only the first matching case runs |
| `<for variable start end step>` | Loop with a counter, including the end |
| `<foreach variable in>` | Loop over the elements of a list |
| `<while test>` | Loop as long as the condition is true |
| `<procedure name>` | Defines commands with parameters, see below |
| `<call procedure>` with `<argument>` | Runs a procedure |
| `<try>` with `<catch message line>`, `<finally>` | Handles errors, see below |
| `<throw message>` | Stops with an error |
| `<out value name>` | Result for the caller. A name that is used again replaces the earlier value |

A variable is visible up to the end of the surrounding element.

### Lists

```xml
<variable name="coupons" type="double[]" value="[2.5, 3, 3.5]"/>
<append name="coupons" value="coupons[3] + 0.5"/>
<foreach variable="c" in="coupons">...</foreach>
```

Indexes start with 1, `[]` is an empty list. Storing a list in another variable copies it. `len(x)`, `total(x)`, `min(x)` and `max(x)` work on lists.

### Procedures

```xml
<procedure name="annuity">
  <parameter name="rate" type="double"/>
  <parameter name="years" type="int" value="10"/>
  <parameter name="result" type="double" value="0" output="true"/>
  <for variable="i" start="1" end="years">
    <assign name="result" value="result + 1/(1 + rate)^i"/>
  </for>
</procedure>

<call procedure="annuity">
  <argument name="rate" value="0.03"/>
  <argument name="result" into="factor"/>
</call>
```

A parameter with a `value` can be left out. Results are returned only through parameters with `output="true"`, a procedure cannot change other variables of the script. It can call procedures defined before it, but not itself.

### Errors

```xml
<try>
  <assign name="ratio" value="a / b"/>
  <catch message="text" line="number">
    <assign name="ratio" value="0"/>
  </catch>
  <finally>...</finally>
</try>
```

The attributes of `catch` are optional names for the message and the line of the error. If a run exceeds its limits it ends at once: neither `catch` nor `finally` is executed.

## Formulas

- Numbers use a decimal point: `0.5`, `1e-3`. Strings use single quotes: `'text'`.
- Operators from strongest to weakest: `^`, sign, `* /`, `+ -`, comparisons, `not`, `and`, `xor`, `or`.
- Powers are evaluated from right to left: `2^3^2` is 512, `-2^2` is -4.
- Comparisons are `lt le gt ge eq ne`, so `<` need not be escaped in XML. The symbols `< <= > >= == != && || ## !` work as well.
- `/` always gives a `double`. Use `int()` (truncates) or `round()` to get an `int`.
- Dates: `date('2026-12-24')`, `d + 30`, `d2 - d1`, `year(d)`, `month(d)`, `day(d)`.
- Functions: `exp ln log sqrt abs sgn int round min max if sum prod len total`, the trigonometric functions `sin cos tan cot sec csc arcsin arccos arctan` and `sinh cosh tanh`. `log` has the base 10.
- `sum(i, 1, 10, i^2)` and `prod(...)` add up or multiply a formula.
- Storing a result that is infinite or undefined, such as `1/0`, is an error.

## Monte Carlo simulation

`<simulation paths seed years steps>` contains, in this order:

| Element | Meaning |
| --- | --- |
| `<state name start>` | Value that is carried from one time step to the next |
| `<normal name>`, `<uniform name>` | A new random number for each time step |
| `<schedule name every>` | True if the end of the time step is a multiple of this number of steps |
| `<timestep>` | Commands for one step. `<next name value>` sets a state for the next step |
| `<result name value>` | Formula at the end of each path |
| `<mean of into error>` | Stores the mean, and optionally its standard error, in variables |
| `<quantile of level into>` | Stores a quantile in a variable |

The first three can be mixed. During a step all formulas see the old states, so the order of `next` does not matter. `dt` is the length of a step in years, `t` the time at its start.

Inside `timestep` a script can calculate and define its own variables, but not change variables from outside. It can call procedures that only calculate. Results are the same for each run with the same seed, whatever the number of threads.

## Market data

The building block for bonds and prices from the FiMaLib database is described in [fimalib-marketdata](../fimalib-marketdata/README.md).

## Limits

Each run has limits for calculation steps, time and memory (`ScriptLimits`). A script that exceeds them ends with a `ScriptLimitException`. Scripts cannot access files, the network or Java classes, and a database only through a building block that the operator adds. XML document type definitions are rejected.

Memory limits cover strings, lists and simulation results. They are estimates and do not cover the whole Java process. A public service should run scripts in a separate process as well.
