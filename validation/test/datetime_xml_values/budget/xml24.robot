*** Settings ***
Library    DateTime
Library    XML
Library    String
Library    Collections
*** Test Cases ***
Budget
    ${target}    Set Variable    Actual Keyword
    &{data}    Create Dictionary    x=value
    FOR    ${a}    IN RANGE    32
        FOR    ${b}    IN RANGE    32
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            ${x}    Parse XML    <root>value</root>
            Run Keyword    ${target}
        END
    END
*** Keywords ***
Actual Keyword
    No Operation
