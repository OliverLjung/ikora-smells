*** Settings ***
Library    feeder.py

*** Test Cases ***
eval_resource
    ${name}    Evaluate    "".join(map(chr, [109,97,114,107,101,114,46,114,101,115,111,117,114,99,101]))
    Import Resource    ${CURDIR}/assets/${name}
    ${v}    Resource Marker
    Should Be Equal    ${v}    reached
