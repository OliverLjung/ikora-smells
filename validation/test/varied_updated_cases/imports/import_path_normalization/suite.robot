*** Settings ***
Library    OperatingSystem

*** Test Cases ***
Import Path Normalization
    ${file}    Normalize Path    ${CURDIR}/assets/../assets/marker.resource
    Import Resource    ${file}
    ${value}    Resource Marker
    Should Be Equal    ${value}    imported
