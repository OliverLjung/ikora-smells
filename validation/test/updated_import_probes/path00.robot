*** Settings ***

*** Test Cases ***
Python method path import
    ${path}    Evaluate    'RESOURCE WITH SPACE.RESOURCE'.lower()
    Import Resource    ${CURDIR}/nested/${path}
    Resource Target
