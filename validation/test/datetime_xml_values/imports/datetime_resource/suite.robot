*** Settings ***
Library    DateTime

*** Test Cases ***
datetime_resource
    ${name}    Convert Date    2024-01-02    result_format=%Y-%m-%d
    Import Resource    ${CURDIR}/assets/${name}.resource
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
