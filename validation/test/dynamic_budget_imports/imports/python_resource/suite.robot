*** Settings ***
Library    feeder.py

*** Test Cases ***
python_resource
    ${name}    Get Resource Filename
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
