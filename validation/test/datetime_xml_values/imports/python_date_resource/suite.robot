*** Settings ***
Library    DateTime

*** Test Cases ***
python_date_resource
    ${name}    Evaluate    __import__("datetime").datetime(2024,1,2).strftime("%Y-%m-%d")
    Import Resource    ${CURDIR}/assets/${name}.resource
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
