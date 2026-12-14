*** Settings ***
Library    DateTime

*** Test Cases ***
random_resource
    ${name}    Evaluate    __import__("random").Random(7).choice(["marker.resource"])
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
