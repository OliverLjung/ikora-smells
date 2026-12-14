*** Settings ***
Library    XML
Library    String

*** Test Cases ***
xml_alias
    ${xml}    Parse XML    <config name="AliasTool"/>
    ${alias}    Get Element Attribute    ${xml}    name
    Import Library    ${CURDIR}/assets/Tool.py    AS    ${alias}
    ${v}    AliasTool.Launch Action
    Should Be Equal    ${v}    reached
