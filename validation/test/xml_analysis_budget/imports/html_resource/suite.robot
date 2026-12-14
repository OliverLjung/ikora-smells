*** Settings ***
Library    XML
Library    String

*** Test Cases ***
html_resource
    ${name}    Evaluate    __import__("html").unescape("marker&#46;resource")
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
