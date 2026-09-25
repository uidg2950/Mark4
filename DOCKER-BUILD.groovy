containers=["dev12", "dev14", "dev16", "int12", "int16", "nxp16", "qcom12", "qcom14", "qcom16"]
credentials='f5612192-0817-422a-a13f-db929e0bd784'
mainline = params.GERRIT_REFSPEC == null
parsing_rule_path="scripts/parsers/build"
remote="buic-scm:p1/project/common/telematics-docker"

def branch = params.GERRIT_REFSPEC ? params.GERRIT_REFSPEC : 'master'
def checkout_extensions = [[$class: 'CleanBeforeCheckout']]

node('dpvx0014x'){
    try{
        stage('bootstrap'){
            if (mainline){
                echo "================== MAINLINE BUILD =================="
                git credentialsId: "${credentials}", url: "${remote}"
            } else {
                echo "===================== CI BUILD ====================="
                checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${branch}"]], doGenerateSubmoduleConfigurations: false, extensions: checkout_extensions, submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote}",  name: 'origin', refspec: "${params.GERRIT_REFSPEC}:${params.GERRIT_REFSPEC}"]]]
            }

            echo "================ CLEAN OLD CONTAINERS ================"
            sh('containers=$(docker images -a --filter=dangling=true -q); [[ -n ${containers} ]] && docker rmi -f ${containers} || true')
            sh('containers=$(docker ps --filter=status=exited --filter=status=created -q); [[ -n ${containers} ]] && docker rm -f ${containers} || true')

        } /* bootstrap */

        for (container in containers){
            stage("build ${container}"){
                echo "================ BUILD ================"
                sh("./start_docker.sh -c -b ${container}")
            } /* build */
        }

        stage('push'){
            if (mainline){
                for (container in containers){
                    echo "================ PROMOTE ================"
                    sh("docker tag telematics-${container} telematics.buic-scm-ias.automotive-wan.com/telematics:telematics-${container}")
                    sh("docker push telematics.buic-scm-ias.automotive-wan.com/telematics:telematics-${container}")
                }
            }
        } /* push */
    } finally {
        step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule_path, unstableOnWarning: false, useProjectRule: true])
    }
}
