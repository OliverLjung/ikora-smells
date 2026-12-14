*** Settings ***
Library    OperatingSystem
Library    String

*** Test Cases ***
text_resource
    ${name}    Get File    ${CURDIR}/file.txt
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
