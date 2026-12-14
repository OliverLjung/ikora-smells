*** Settings ***
Library    Collections
Library    String

*** Test Cases ***
hex_resource
    ${name}    Evaluate    bytes.fromhex("6d61726b65722e7265736f75726365").decode()
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
