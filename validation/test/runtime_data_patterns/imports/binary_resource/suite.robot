*** Settings ***
Library    OperatingSystem
Library    String

*** Test Cases ***
binary_resource
    ${bytes}    Get Binary File    ${CURDIR}/file.txt
    ${name}    Decode Bytes To String    ${bytes}    UTF-8
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
