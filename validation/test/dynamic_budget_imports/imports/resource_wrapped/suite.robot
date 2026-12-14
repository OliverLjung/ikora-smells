*** Settings ***
Library    feeder.py

*** Test Cases ***
resource_wrapped
    ${name}    Get Resource Filename
    Run Keyword    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
