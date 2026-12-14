*** Settings ***
Library    XML
Library    String

*** Test Cases ***
xml_library
    ${xml}    Parse XML    <config name="Tool.py"/>
    ${name}    Get Element Attribute    ${xml}    name
    Import Library    ${CURDIR}/assets/${name}
    ${v}    Launch Action
    Should Be Equal    ${v}    reached
