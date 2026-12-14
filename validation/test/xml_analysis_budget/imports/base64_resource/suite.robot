*** Settings ***
Library    XML
Library    String

*** Test Cases ***
base64_resource
    ${name}    Evaluate    __import__("base64").b64decode("bWFya2VyLnJlc291cmNl").decode()
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
