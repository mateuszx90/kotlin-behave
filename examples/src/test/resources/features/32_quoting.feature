# Example 32: Quoted and bare values
# Demonstrates: what quotes in a step decide, and one step written both ways

Feature: Quoted and bare values

  Scenario: A quoted value may have spaces
    Given the shelter has "Rex the Great"
    When I adopt "Rex the Great"
    Then the shelter is empty

  Scenario Outline: The same steps with a bare variable - <name>
    Given the shelter has <name>
    When I put <name> in kennel <kennel>
    Then the sign on kennel <kennel> says "<sign>"

    Examples:
      | name | kennel | sign         |
      | Rex  | A1     | Rex, a dog   |
      | Mia  | B2     | Mia, a tabby |
