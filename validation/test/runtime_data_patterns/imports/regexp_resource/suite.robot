*** Settings ***
Library    OperatingSystem
Library    String

*** Test Cases ***
regexp_resource
    ${text}    Get File    ${CURDIR}/config.txt
    @{found}    Get Regexp Matches    ${text}    (?<=resource=)[a-z.]+
    Import Resource    ${CURDIR}/assets/${found}[0]
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
