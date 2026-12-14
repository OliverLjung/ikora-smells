*** Settings ***
Library    XML
Library    String

*** Test Cases ***
xml_resource
    ${xml}    Parse XML    <config>marker.resource</config>
    ${name}    Get Element Text    ${xml}
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
