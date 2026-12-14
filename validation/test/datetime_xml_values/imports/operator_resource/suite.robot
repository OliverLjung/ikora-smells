*** Settings ***
Library    DateTime

*** Test Cases ***
operator_resource
    ${name}    Evaluate    __import__("operator").methodcaller("replace", "_", ".")("marker_resource")
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
