*** Settings ***

*** Test Cases ***
Python join path import
    ${path}    Evaluate    ''.join(['resource with ', 'space.resource'])
    Import Resource    ${CURDIR}/nested/${path}
    Resource Target
